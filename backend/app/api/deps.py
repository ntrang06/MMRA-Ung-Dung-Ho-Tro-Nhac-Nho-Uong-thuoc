import logging
import hashlib
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Annotated

from fastapi import Depends, HTTPException
from fastapi.security import (
    HTTPAuthorizationCredentials,
    HTTPBearer,
)
from firebase_admin import auth

from app.core.firebase import get_firebase_app
from app.core.config import get_settings


logger = logging.getLogger(__name__)

bearer = HTTPBearer(auto_error=False)


def _auth_diagnostic(**fields: object) -> None:
    try:
        enabled = get_settings().app_env.lower() == "development"
    except Exception:
        enabled = False
    if not enabled:
        return

    logger.info(
        "[auth-diagnostic] %s",
        " ".join(f"{key}={value}" for key, value in fields.items()),
    )


@dataclass(frozen=True)
class CurrentUser:
    uid: str
    is_admin: bool = False


def unauthorized() -> HTTPException:
    return HTTPException(
        status_code=401,
        detail={
            "code": "unauthenticated",
            "message": "Vui lòng đăng nhập lại.",
        },
        headers={
            "WWW-Authenticate": "Bearer",
        },
    )


def forbidden() -> HTTPException:
    return HTTPException(
        status_code=403,
        detail={
            "code": "permission_denied",
            "message": (
                "Bạn không có quyền thực hiện "
                "thao tác này."
            ),
        },
    )


def get_current_user(
    credentials: Annotated[
        HTTPAuthorizationCredentials | None,
        Depends(bearer),
    ],
) -> CurrentUser:
    now_str = datetime.now(timezone.utc).isoformat()

    # Không cho phép truy cập nếu thiếu Firebase ID Token.
    if (
        credentials is None
        or credentials.scheme.lower() != "bearer"
    ):
        _auth_diagnostic(
            authorization_present=False,
            auth_result="missing_or_invalid_bearer",
            http_status=401,
        )
        raise unauthorized()

    fingerprint = hashlib.sha256(
        credentials.credentials.encode("utf-8")
    ).hexdigest()[:12]
    _auth_diagnostic(
        authorization_present=True,
        scheme=credentials.scheme.lower(),
        token_fingerprint=fingerprint,
        auth_result="verification_started",
    )

    try:
        firebase_app = get_firebase_app()
        options = getattr(firebase_app, "options", None)
        project_id = options.get("projectId") if isinstance(options, dict) else "mock-project"
    except Exception as error:
        logger.error(
            "[%s] Firebase initialization failed: %s",
            now_str,
            type(error).__name__,
        )
        _auth_diagnostic(
            token_fingerprint=fingerprint,
            auth_result="firebase_initialization_error",
            exception=type(error).__name__,
            http_status=503,
        )
        raise HTTPException(
            status_code=503,
            detail={
                "code": "auth_unavailable",
                "message": (
                    "Chưa xác thực được. "
                    "Vui lòng thử lại."
                ),
            },
        ) from None

    try:
        # Firebase xác minh chữ ký, thời hạn token,
        # tài khoản bị vô hiệu hóa và token bị thu hồi.
        claims = auth.verify_id_token(
            credentials.credentials,
            app=firebase_app,
            check_revoked=True,
        )

    except (
        auth.InvalidIdTokenError,
        auth.ExpiredIdTokenError,
        auth.RevokedIdTokenError,
        auth.UserDisabledError,
        auth.UserNotFoundError,
        ValueError,
    ) as error:
        logger.warning(
            "[%s] Firebase ID token rejected [%s] (Project: %s)",
            now_str,
            type(error).__name__,
            project_id,
        )
        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="token_rejected",
            exception=type(error).__name__,
            http_status=401,
        )
        raise unauthorized() from None

    except (
        auth.CertificateFetchError,
    ) as error:
        logger.error(
            "[%s] Firebase certificate fetch failed [%s] (Project: %s)",
            now_str,
            type(error).__name__,
            project_id,
        )
        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="verification_unavailable",
            exception=type(error).__name__,
            http_status=503,
        )
        raise HTTPException(
            status_code=503,
            detail={
                "code": "auth_unavailable",
                "message": (
                    "Dịch vụ xác thực tạm thời không khả dụng. "
                    "Vui lòng thử lại."
                ),
            },
        ) from None

    except Exception as error:
        # Không ghi ID Token vào log.
        logger.error(
            "[%s] Firebase verification unexpected error [%s] (Project: %s)",
            now_str,
            type(error).__name__,
            project_id,
        )
        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="verification_unexpected_error",
            exception=type(error).__name__,
            http_status=503,
        )
        raise HTTPException(
            status_code=503,
            detail={
                "code": "auth_unavailable",
                "message": (
                    "Chưa xác thực được. "
                    "Vui lòng thử lại."
                ),
            },
        ) from None

    uid = claims.get("uid")

    if (
        not isinstance(uid, str)
        or not uid
        or "/" in uid
    ):
        logger.warning(
            "[%s] Auth failed: Invalid UID in token claims (Project: %s)",
            now_str,
            project_id,
        )
        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="invalid_uid_claim",
            http_status=401,
        )
        raise unauthorized()

    # Chỉ tin tưởng custom claim đã được Firebase
    # xác minh trong ID Token.
    #
    # Không đọc quyền Admin từ dữ liệu do Android
    # hoặc Web gửi lên.
    #
    # Chỉ chấp nhận giá trị boolean True.
    is_admin = claims.get("admin") is True

    _auth_diagnostic(
        token_fingerprint=fingerprint,
        project_id=project_id,
        uid=uid,
        admin_claim=is_admin,
        auth_result="verified",
    )

    return CurrentUser(
        uid=uid,
        is_admin=is_admin,
    )


def get_admin_user(
    user: Annotated[
        CurrentUser,
        Depends(get_current_user),
    ],
) -> CurrentUser:
    # Backend kiểm tra quyền Admin,
    # không phụ thuộc kiểm tra trên giao diện.
    if not user.is_admin:
        _auth_diagnostic(
            uid=user.uid,
            admin_claim=False,
            auth_result="permission_denied",
            http_status=403,
        )
        raise forbidden()

    return user


# Dependency cho tất cả API yêu cầu đăng nhập.
AuthenticatedUser = Annotated[
    CurrentUser,
    Depends(get_current_user),
]


# Dependency chỉ dành cho các API Admin.
AdminUser = Annotated[
    CurrentUser,
    Depends(get_admin_user),
]

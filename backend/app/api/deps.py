import logging
import hashlib
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Annotated

import google.auth.exceptions
import requests.exceptions
from fastapi import Depends, HTTPException
from fastapi.security import (
    HTTPAuthorizationCredentials,
    HTTPBearer,
)
from firebase_admin import auth

from app.core.firebase import get_firebase_app
from app.core.config import get_settings
from app.api.v1.shared import ADMIN_MEMBERS_COLLECTION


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
    role: str | None = None
    is_super_admin: bool = False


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


def auth_unavailable() -> HTTPException:
    return HTTPException(
        status_code=503,
        detail={
            "code": "auth_unavailable",
            "message": (
                "Dịch vụ xác thực tạm thời không khả dụng. "
                "Vui lòng thử lại."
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

    # Không cho phép truy cập nếu thiếu Bearer token.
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

    token = credentials.credentials

    # Firebase ID Token phải là chuỗi không rỗng.
    # Không ghi token thật vào log.
    if not isinstance(token, str) or not token.strip():
        _auth_diagnostic(
            authorization_present=True,
            auth_result="empty_or_invalid_token",
            http_status=401,
        )
        raise unauthorized()

    fingerprint = hashlib.sha256(
        token.encode("utf-8")
    ).hexdigest()[:12]

    _auth_diagnostic(
        authorization_present=True,
        scheme=credentials.scheme.lower(),
        token_fingerprint=fingerprint,
        auth_result="verification_started",
    )

    # Khởi tạo Firebase Admin SDK.
    try:
        firebase_app = get_firebase_app()
        options = getattr(firebase_app, "options", None)

        project_id = (
            options.get("projectId")
            if options is not None and hasattr(options, "get")
            else "unknown-project"
        )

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

        raise auth_unavailable() from None

    # Xác minh Firebase ID Token.
    try:
        claims = auth.verify_id_token(
            token,
            app=firebase_app,
            check_revoked=True,
        )

    # Token không hợp lệ, hết hạn, bị thu hồi,
    # tài khoản bị vô hiệu hóa hoặc không còn tồn tại.
    except (
        auth.InvalidIdTokenError,
        auth.ExpiredIdTokenError,
        auth.RevokedIdTokenError,
        auth.UserDisabledError,
        auth.UserNotFoundError,
    ) as error:
        logger.warning(
            "[%s] Firebase ID token rejected "
            "[%s] (Project: %s, Reason: %s)",
            now_str,
            type(error).__name__,
            project_id,
            str(error)[:300],
        )
        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="token_rejected",
            exception=type(error).__name__,
            http_status=401,
        )

        raise unauthorized() from None

    # Lỗi Google Authentication / ADC.
    # TransportError cũng được bao phủ vì nó kế thừa GoogleAuthError.
    except google.auth.exceptions.GoogleAuthError as error:
        logger.error(
            "[%s] Google authentication error [%s] (Project: %s)",
            now_str,
            type(error).__name__,
            project_id,
        )

        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="google_auth_unavailable",
            exception=type(error).__name__,
            http_status=503,
        )

        raise auth_unavailable() from None

    # Không lấy được Firebase public certificates.
    except auth.CertificateFetchError as error:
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

        raise auth_unavailable() from None

    # Lỗi HTTP/network phát sinh trong quá trình xác minh.
    except requests.exceptions.RequestException as error:
        logger.error(
            "[%s] Firebase verification network error [%s] (Project: %s)",
            now_str,
            type(error).__name__,
            project_id,
        )

        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="verification_network_error",
            exception=type(error).__name__,
            http_status=503,
        )

        raise auth_unavailable() from None

    # Lỗi không dự kiến: không đánh đồng với lỗi token
    # hoặc lỗi dịch vụ xác thực tạm thời.
    except Exception as error:
        logger.exception(
            "[%s] Unexpected Firebase verification error [%s] (Project: %s)",
            now_str,
            type(error).__name__,
            project_id,
        )

        _auth_diagnostic(
            token_fingerprint=fingerprint,
            project_id=project_id,
            auth_result="verification_unexpected_error",
            exception=type(error).__name__,
            http_status=500,
        )

        raise HTTPException(
            status_code=500,
            detail={
                "code": "auth_internal_error",
                "message": "Đã xảy ra lỗi nội bộ khi xác thực.",
            },
        ) from None

    # Kiểm tra UID trong Firebase claims.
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

    _auth_diagnostic(
        token_fingerprint=fingerprint,
        project_id=project_id,
        uid=uid,
        auth_result="verified",
    )

    return CurrentUser(uid=uid)


def get_admin_user(
    user: Annotated[
        CurrentUser,
        Depends(get_current_user),
    ],
) -> CurrentUser:
    # The Firestore roster is authoritative. Claims are UI hints only.
    try:
        from app.api.v1.shared import get_firestore_client

        snapshot = (
            get_firestore_client()
            .collection(ADMIN_MEMBERS_COLLECTION)
            .document(user.uid)
            .get()
        )

        data = snapshot.to_dict() if snapshot.exists else None

    except Exception as error:
        logger.error(
            "Admin roster lookup failed: %s",
            type(error).__name__,
        )

        raise HTTPException(
            status_code=503,
            detail={
                "code": "authorization_unavailable",
                "message": (
                    "Không thể xác minh quyền quản trị "
                    "lúc này."
                ),
            },
        ) from None

    if (
        not data
        or data.get("role") not in {"admin", "super_admin"}
        or data.get("status") != "active"
        or data.get("uid") != user.uid
    ):
        _auth_diagnostic(
            uid=user.uid,
            admin_claim=False,
            auth_result="permission_denied",
            http_status=403,
        )

        raise forbidden()

    is_super_admin = False
    role = data["role"]

    if role == "super_admin":
        # A roster marker alone must never promote an arbitrary UID
        # to the privileged role exposed to /admin/me and the Web Admin.
        expected_uid = (
            get_settings().super_admin_uid or ""
        ).strip()

        is_super_admin = bool(
            expected_uid and user.uid == expected_uid
        )

        if not is_super_admin:
            role = "admin"

    return CurrentUser(
        uid=user.uid,
        is_admin=True,
        role=role,
        is_super_admin=is_super_admin,
    )


def get_super_admin_user(
    user: Annotated[
        CurrentUser,
        Depends(get_current_user),
    ],
) -> CurrentUser:
    expected_uid = (
        get_settings().super_admin_uid or ""
    ).strip()

    if not expected_uid or user.uid != expected_uid:
        raise forbidden()

    admin = get_admin_user(user)

    if admin.role != "super_admin":
        raise forbidden()

    return admin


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


SuperAdminUser = Annotated[
    CurrentUser,
    Depends(get_super_admin_user),
]

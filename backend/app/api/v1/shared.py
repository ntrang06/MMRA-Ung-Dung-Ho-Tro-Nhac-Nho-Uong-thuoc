import logging
from datetime import datetime, timezone

from fastapi import HTTPException
from firebase_admin import firestore

from app.core.firebase import get_firebase_app


logger = logging.getLogger(__name__)
ADMIN_AUDIT_LOGS_COLLECTION = "adminAuditLogs"
ADMIN_ROLE_MANAGEMENT_CATEGORY = "admin_role_management"
ADMIN_ROLE_MANAGEMENT_ACTIONS = frozenset({
    "GRANT_ADMIN",
    "ACTIVATE_ADMIN",
    "DEACTIVATE_ADMIN",
    "REVOKE_ADMIN",
})


def is_admin_role_management_audit(data: dict) -> bool:
    """Recognize current and legacy role audit entries without relying on targetUid."""
    return (
        data.get("category") == ADMIN_ROLE_MANAGEMENT_CATEGORY
        or data.get("action") in ADMIN_ROLE_MANAGEMENT_ACTIONS
    )
ADMIN_MEMBERS_COLLECTION = "adminMembers"


def get_firestore_client():
    return firestore.client(app=get_firebase_app())


def now_utc() -> datetime:
    return datetime.now(timezone.utc)


def admin_error(code: str, message: str, http_status: int) -> HTTPException:
    return HTTPException(
        status_code=http_status,
        detail={"code": code, "message": message},
    )


def admin_unavailable() -> HTTPException:
    logger.exception("Admin Firestore operation failed.")
    return admin_error(
        "admin_unavailable",
        "Dịch vụ quản trị tạm thời không khả dụng.",
        503,
    )

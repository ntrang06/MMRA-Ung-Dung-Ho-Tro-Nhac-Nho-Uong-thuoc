import logging
from datetime import datetime, timezone

from fastapi import HTTPException
from firebase_admin import firestore

from app.core.firebase import get_firebase_app


logger = logging.getLogger(__name__)
ADMIN_AUDIT_LOGS_COLLECTION = "adminAuditLogs"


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

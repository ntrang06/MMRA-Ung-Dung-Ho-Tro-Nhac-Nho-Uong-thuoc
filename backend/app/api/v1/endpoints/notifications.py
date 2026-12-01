import logging
from datetime import datetime, timezone
from typing import Annotated, Any
from uuid import uuid4

from fastapi import APIRouter, HTTPException, Path, Query, Response, status
from google.api_core.exceptions import GoogleAPICallError
from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.api.deps import AdminUser, AuthenticatedUser
from app.api.v1.shared import (
    ADMIN_AUDIT_LOGS_COLLECTION,
    admin_error,
    admin_unavailable,
    get_firestore_client,
    now_utc,
)

logger = logging.getLogger(__name__)

# Client Router: /api/v1/notifications
router = APIRouter(
    prefix="/notifications",
    tags=["Notifications"],
)

# Admin Router: /api/v1/admin/notifications
admin_router = APIRouter(
    prefix="/admin/notifications",
    tags=["Admin"],
)

NOTIFICATIONS_COLLECTION = "notifications"
NotificationId = Annotated[str, Path(min_length=1, max_length=128)]


# ============================================================
# 1. SCHEMAS
# ============================================================


class NotificationInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    title: str = Field(min_length=1, max_length=200)
    content: str = Field(min_length=1, max_length=5000)
    targetAudience: str = Field(default="Tất cả người dùng", max_length=100)

    @field_validator("title", "content", "targetAudience")
    @classmethod
    def clean_text(cls, value: str) -> str:
        return value.strip()


class NotificationUpdateInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    title: str | None = Field(default=None, min_length=1, max_length=200)
    content: str | None = Field(default=None, min_length=1, max_length=5000)
    targetAudience: str | None = Field(default=None, max_length=100)


class NotificationItemResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    notificationId: str
    title: str
    content: str
    targetAudience: str
    status: str
    sentAt: datetime | None = None
    createdAt: datetime


class NotificationsListResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[NotificationItemResponse]


# ============================================================
# 2. HELPERS
# ============================================================


def _snapshot_to_notification(notif_id: str, data: dict[str, Any]) -> NotificationItemResponse:
    created_at = data.get("createdAt")
    if isinstance(created_at, datetime):
        if created_at.tzinfo is None:
            created_at = created_at.replace(tzinfo=timezone.utc)
    else:
        created_at = datetime.min.replace(tzinfo=timezone.utc)

    sent_at = data.get("sentAt")
    if isinstance(sent_at, datetime):
        if sent_at.tzinfo is None:
            sent_at = sent_at.replace(tzinfo=timezone.utc)

    return NotificationItemResponse(
        notificationId=notif_id,
        title=str(data.get("title") or ""),
        content=str(data.get("content") or ""),
        targetAudience=str(data.get("targetAudience") or "Tất cả người dùng"),
        status=str(data.get("status") or "Bản nháp"),
        sentAt=sent_at,
        createdAt=created_at,
    )


# ============================================================
# 3. CLIENT ENDPOINTS
# ============================================================


@router.get(
    "",
    response_model=NotificationsListResponse,
)
def list_client_notifications(
    user: AuthenticatedUser,
    response: Response,
):
    """Lấy danh sách thông báo hệ thống đã gửi cho người dùng."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        snapshots = list(
            db.collection(NOTIFICATIONS_COLLECTION)
            .where("status", "==", "Đã gửi")
            .stream()
        )
    except GoogleAPICallError:
        logger.exception("Failed to read client notifications from Firestore.")
        raise HTTPException(
            status_code=503,
            detail={
                "code": "notifications_unavailable",
                "message": "Ch?a t?i ???c th?ng b?o. Vui l?ng th? l?i.",
            },
        ) from None

    items = []
    for snapshot in snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        items.append(_snapshot_to_notification(snapshot.id, data))

    items.sort(key=lambda x: x.createdAt, reverse=True)
    return NotificationsListResponse(items=items)


# ============================================================
# 4. ADMIN ENDPOINTS
# ============================================================


@admin_router.get(
    "",
    response_model=NotificationsListResponse,
)
def list_admin_notifications(
    admin: AdminUser,
    response: Response,
    search: Annotated[str | None, Query(max_length=100)] = None,
    status: Annotated[str | None, Query(max_length=50)] = None,
):
    """Admin: Liệt kê danh sách thông báo hệ thống."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        snapshots = list(db.collection(NOTIFICATIONS_COLLECTION).stream())
    except GoogleAPICallError:
        raise admin_unavailable() from None

    items: list[NotificationItemResponse] = []

    for snapshot in snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        notif = _snapshot_to_notification(snapshot.id, data)

        if status and notif.status.casefold() != status.strip().casefold():
            continue
        if search:
            needle = search.strip().casefold()
            haystack = " ".join([notif.title, notif.content]).casefold()
            if needle not in haystack:
                continue

        items.append(notif)

    items.sort(key=lambda x: x.createdAt, reverse=True)
    return NotificationsListResponse(items=items)


@admin_router.post(
    "",
    response_model=NotificationItemResponse,
    status_code=status.HTTP_201_CREATED,
)
def create_notification(
    payload: NotificationInput,
    admin: AdminUser,
    response: Response,
):
    """Admin: Tạo thông báo mới (lưu dạng bản nháp)."""
    response.headers["Cache-Control"] = "no-store"

    notif_id = f"NT-{uuid4().hex[:3].upper()}{uuid4().hex[:3].upper()}"
    now = now_utc()

    notif_data = {
        "title": payload.title,
        "content": payload.content,
        "targetAudience": payload.targetAudience,
        "status": "Bản nháp",
        "sentAt": None,
        "createdAt": now,
        "updatedAt": now,
        "createdByUid": admin.uid,
    }

    try:
        db = get_firestore_client()
        db.collection(NOTIFICATIONS_COLLECTION).document(notif_id).set(notif_data)

        # Audit log
        log_id = uuid4().hex
        db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id).set({
            "actorUid": admin.uid,
            "action": "CREATE_NOTIFICATION_DRAFT",
            "resourceType": NOTIFICATIONS_COLLECTION,
            "resourceId": notif_id,
            "createdAt": now,
        })
    except GoogleAPICallError:
        raise admin_unavailable() from None

    return _snapshot_to_notification(notif_id, notif_data)


@admin_router.put(
    "/{notification_id}",
    response_model=NotificationItemResponse,
)
def update_notification(
    notification_id: NotificationId,
    payload: NotificationUpdateInput,
    admin: AdminUser,
    response: Response,
):
    """Admin: Cập nhật / chỉnh sửa thông báo (bản nháp hoặc trước khi gửi)."""
    response.headers["Cache-Control"] = "no-store"
    now = now_utc()

    try:
        db = get_firestore_client()
        ref = db.collection(NOTIFICATIONS_COLLECTION).document(notification_id)
        snapshot = ref.get()

        if not snapshot.exists:
            raise admin_error("notification_not_found", "Không tìm thấy thông báo.", 404)

        current_data = snapshot.to_dict() or {}
        updates: dict[str, Any] = {"updatedAt": now}
        if payload.title is not None:
            updates["title"] = payload.title
        if payload.content is not None:
            updates["content"] = payload.content
        if payload.targetAudience is not None:
            updates["targetAudience"] = payload.targetAudience

        ref.update(updates)

        # Audit log
        log_id = uuid4().hex
        db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id).set({
            "actorUid": admin.uid,
            "action": "UPDATE_NOTIFICATION",
            "resourceType": NOTIFICATIONS_COLLECTION,
            "resourceId": notification_id,
            "createdAt": now,
        })

        merged = {**current_data, **updates}
        return _snapshot_to_notification(notification_id, merged)
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None


@admin_router.post(
    "/{notification_id}/send",
    response_model=NotificationItemResponse,
)
def send_notification(
    notification_id: NotificationId,
    admin: AdminUser,
    response: Response,
):
    """Admin: Gửi thông báo hệ thống đến đối tượng nhận."""
    response.headers["Cache-Control"] = "no-store"
    now = now_utc()

    try:
        db = get_firestore_client()
        ref = db.collection(NOTIFICATIONS_COLLECTION).document(notification_id)
        snapshot = ref.get()

        if not snapshot.exists:
            raise admin_error("notification_not_found", "Không tìm thấy thông báo.", 404)

        current_data = snapshot.to_dict() or {}
        updates = {
            "status": "Đã gửi",
            "sentAt": now,
            "updatedAt": now,
        }

        ref.update(updates)

        # Audit log
        log_id = uuid4().hex
        db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id).set({
            "actorUid": admin.uid,
            "action": "SEND_NOTIFICATION",
            "resourceType": NOTIFICATIONS_COLLECTION,
            "resourceId": notification_id,
            "createdAt": now,
        })

        merged = {**current_data, **updates}
        return _snapshot_to_notification(notification_id, merged)
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None


@admin_router.delete(
    "/{notification_id}",
    status_code=status.HTTP_204_NO_CONTENT,
)
def delete_notification(
    notification_id: NotificationId,
    admin: AdminUser,
    response: Response,
):
    """Admin: Xóa thông báo hệ thống."""
    response.headers["Cache-Control"] = "no-store"
    now = now_utc()

    try:
        db = get_firestore_client()
        ref = db.collection(NOTIFICATIONS_COLLECTION).document(notification_id)
        snapshot = ref.get()

        if not snapshot.exists:
            raise admin_error("notification_not_found", "Không tìm thấy thông báo.", 404)

        ref.delete()

        # Audit log
        log_id = uuid4().hex
        db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id).set({
            "actorUid": admin.uid,
            "action": "DELETE_NOTIFICATION",
            "resourceType": NOTIFICATIONS_COLLECTION,
            "resourceId": notification_id,
            "createdAt": now,
        })
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None

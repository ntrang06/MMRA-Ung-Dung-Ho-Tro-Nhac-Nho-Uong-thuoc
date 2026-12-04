import logging
import json
from datetime import datetime, timezone
from typing import Annotated, Any
from uuid import uuid4

from fastapi import APIRouter, HTTPException, Path, Query, Response, status
from firebase_admin import messaging
from google.api_core.exceptions import GoogleAPICallError
from google.cloud import firestore as google_firestore
from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.api.deps import AdminUser, AuthenticatedUser
from app.api.v1.shared import (
    ADMIN_AUDIT_LOGS_COLLECTION,
    admin_error,
    admin_unavailable,
    get_firestore_client,
    now_utc,
)
from app.core.firebase import get_firebase_app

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
    recipientCount: int = 0
    successCount: int = 0
    failureCount: int = 0
    auditStatus: str | None = None
    retryBlocked: bool = False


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

    raw_status = str(data.get("status") or "draft").strip()
    status_value = raw_status
    if _is_sent_status(raw_status):
        status_value = "sent"
    elif _is_draft_status(raw_status):
        status_value = "draft"
    elif _is_failed_status(raw_status):
        status_value = "failed"
    elif raw_status.casefold() in {"partially_sent", "gửi một phần"}:
        status_value = "partially_sent"
    elif raw_status.casefold() in {"pending", "đang gửi"}:
        status_value = "pending"

    return NotificationItemResponse(
        notificationId=notif_id,
        title=str(data.get("title") or ""),
        content=str(data.get("content") or ""),
        targetAudience=str(data.get("targetAudience") or "Tất cả người dùng"),
        status=status_value,
        sentAt=sent_at,
        createdAt=created_at,
        recipientCount=int(data.get("recipientCount") or 0),
        successCount=int(data.get("successCount") or 0),
        failureCount=int(data.get("failureCount") or 0),
        auditStatus=data.get("auditStatus"),
        retryBlocked=bool(data.get("retryBlocked", False)),
    )


def _is_sent_status(value: Any) -> bool:
    return str(value or "").strip().casefold() in {"sent", "đã gửi"}


def _is_draft_status(value: Any) -> bool:
    return str(value or "").strip().casefold() in {"draft", "bản nháp"}


def _is_failed_status(value: Any) -> bool:
    return str(value or "").strip().casefold() in {"failed", "gửi lỗi"}


def _is_editable_notification(data: dict[str, Any]) -> bool:
    if _is_draft_status(data.get("status")):
        return True
    return (
        _is_failed_status(data.get("status"))
        and int(data.get("successCount") or 0) == 0
        and data.get("retryBlocked") is not True
    )


def _find_uid_by_email(db: Any, email: str) -> str | None:
    cleaned = email.strip()
    if not cleaned:
        return None
    try:
        from firebase_admin import auth as firebase_auth
        from app.core.firebase import get_firebase_app
        user_record = firebase_auth.get_user_by_email(cleaned, app=get_firebase_app())
        if user_record and user_record.uid:
            return user_record.uid
    except Exception:
        pass

    try:
        snaps = list(db.collection("users").where("email", "==", cleaned).limit(1).stream())
        if snaps and getattr(snaps[0], "exists", True):
            return snaps[0].id
    except Exception:
        pass

    return None


def _device_targets(db: Any, audience: str) -> list[tuple[str, list[Any], str]]:
    audience_clean = audience.strip()
    if not audience_clean:
        raise HTTPException(
            status_code=422,
            detail={"code": "unsupported_notification_audience", "message": "Đối tượng nhận thông báo không được để trống."},
        )

    target_by_token: dict[str, tuple[str, list[Any], str]] = {}
    target_uids: set[str] = set()

    if audience_clean.casefold() in {"tất cả người dùng", "all users", "all"}:
        for user_doc in db.collection("users").stream():
            target_uids.add(user_doc.id)
    else:
        raw = audience_clean
        if raw.lower().startswith("uid:"):
            target_uids.add(raw[4:].strip())
        elif raw.lower().startswith("email:"):
            email_val = raw[6:].strip()
            user_uid = _find_uid_by_email(db, email_val)
            if user_uid:
                target_uids.add(user_uid)
            else:
                logger.warning("Could not resolve user UID for email: %s", email_val)
        elif "@" in raw:
            user_uid = _find_uid_by_email(db, raw)
            if user_uid:
                target_uids.add(user_uid)
            else:
                logger.warning("Could not resolve user UID for email: %s", raw)
        else:
            target_uids.add(raw)

    for uid in target_uids:
        if not uid:
            continue
        user_ref = db.collection("users").document(uid)
        try:
            device_docs = list(user_ref.collection("devices").stream())
            print("DEBUG TARGETS:", uid, device_docs)
        except Exception as e:
            print("DEBUG TARGET ERROR:", e)
            continue
        for device_doc in device_docs:
            if not getattr(device_doc, "exists", True):
                continue
            device = device_doc.to_dict() or {}
            token = str(device.get("fcmToken") or "").strip()
            if token and device.get("notificationsEnabled") is not False:
                device_ref = user_ref.collection("devices").document(device_doc.id)
                if token in target_by_token:
                    target_by_token[token][1].append(device_ref)
                else:
                    target_by_token[token] = (token, [device_ref], device_doc.id)

    return list(target_by_token.values())


def _send_fcm(title: str, content: str, notification_id: str, targets: list[tuple[str, list[Any], str]]) -> tuple[int, int]:
    success_count = 0
    failure_count = 0
    for offset in range(0, len(targets), 500):
        batch = targets[offset:offset + 500]
        messages = [
            messaging.Message(
                notification=messaging.Notification(
                    title=title,
                    body=content,
                ),
                data={
                    "title": title,
                    "body": content,
                    "notificationId": notification_id,
                    "destination": "notifications",
                },
                android=messaging.AndroidConfig(
                    priority="high",
                    notification=messaging.AndroidNotification(
                        sound="default",
                        channel_id="mmra_medication_reminders",
                    ),
                ),
                token=item[0],
            )
            for item in batch
        ]
        result = messaging.send_each(messages, app=get_firebase_app())
        success_count += result.success_count
        failure_count += result.failure_count
        for target, response_item in zip(batch, result.responses):
            error = response_item.exception
            if isinstance(error, (messaging.UnregisteredError, messaging.SenderIdMismatchError)):
                for device_ref in target[1]:
                    try:
                        device_ref.delete()
                    except Exception as cleanup_error:
                        logger.warning("Could not remove invalid notification device token: %s", type(cleanup_error).__name__)
    return success_count, failure_count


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
        snapshots = list(db.collection(NOTIFICATIONS_COLLECTION).stream())
    except GoogleAPICallError:
        logger.exception("Failed to read client notifications from Firestore.")
        raise HTTPException(
            status_code=503,
            detail={
                "code": "notifications_unavailable",
                "message": "Không tải được thông báo. Vui lòng thử lại.",
            },
        ) from None

    items = []
    user_email = getattr(user, "email", None)
    for snapshot in snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        if not _is_sent_status(data.get("status")):
            continue
        target = str(data.get("targetAudience") or "").strip().casefold()
        if target in {"tất cả người dùng", "all users", "all"}:
            items.append(_snapshot_to_notification(snapshot.id, data))
        elif target.startswith("email:") and user_email:
            if target[6:].strip().casefold() == str(user_email).strip().casefold():
                items.append(_snapshot_to_notification(snapshot.id, data))
        elif target.startswith("uid:"):
            if target[4:].strip() == user.uid:
                items.append(_snapshot_to_notification(snapshot.id, data))
        elif "@" in target and user_email:
            if target == str(user_email).strip().casefold():
                items.append(_snapshot_to_notification(snapshot.id, data))
        elif target == user.uid.casefold():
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

    if not payload.targetAudience.strip():
        raise HTTPException(
            status_code=422,
            detail={"code": "unsupported_notification_audience", "message": "Đối tượng nhận thông báo không được để trống."},
        )
    allowed_audiences = {"tất cả người dùng", "all users", "all"}
    audience_clean = payload.targetAudience.strip()
    if audience_clean.casefold() not in allowed_audiences and not audience_clean.lower().startswith(("uid:", "email:")) and "@" not in audience_clean:
        raise HTTPException(
            status_code=422,
            detail={"code": "unsupported_notification_audience", "message": "Đối tượng nhận thông báo không hợp lệ."},
        )

    notif_id = f"NT-{uuid4().hex[:3].upper()}{uuid4().hex[:3].upper()}"
    now = now_utc()

    notif_data = {
        "title": payload.title,
        "content": payload.content,
        "targetAudience": payload.targetAudience,
        "status": "draft",
        "sentAt": None,
        "createdAt": now,
        "updatedAt": now,
        "createdByUid": admin.uid,
    }

    try:
        db = get_firestore_client()
        notif_ref = db.collection(NOTIFICATIONS_COLLECTION).document(notif_id)
        log_id = uuid4().hex
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)
        audit_data = {
            "actorUid": admin.uid,
            "action": "CREATE_NOTIFICATION_DRAFT",
            "resourceType": NOTIFICATIONS_COLLECTION,
            "resourceId": notif_id,
            "createdAt": now,
            "description": f"Create notification draft · {notif_id}",
            "result": "success",
        }

        @google_firestore.transactional
        def create_with_audit(transaction):
            transaction.create(notif_ref, notif_data)
            transaction.create(audit_ref, audit_data)

        create_with_audit(db.transaction())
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

    if payload.targetAudience is not None and not payload.targetAudience.strip():
        raise HTTPException(
            status_code=422,
            detail={"code": "unsupported_notification_audience", "message": "Đối tượng nhận thông báo không được để trống."},
        )

    try:
        db = get_firestore_client()
        ref = db.collection(NOTIFICATIONS_COLLECTION).document(notification_id)
        updates: dict[str, Any] = {"updatedAt": now}
        if payload.title is not None:
            updates["title"] = payload.title
        if payload.content is not None:
            updates["content"] = payload.content
        if payload.targetAudience is not None:
            updates["targetAudience"] = payload.targetAudience

        log_id = uuid4().hex
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)
        audit_data = {
            "actorUid": admin.uid,
            "action": "UPDATE_NOTIFICATION",
            "resourceType": NOTIFICATIONS_COLLECTION,
            "resourceId": notification_id,
            "createdAt": now,
            "description": f"Update notification · {notification_id}",
            "result": "success",
        }

        @google_firestore.transactional
        def update_with_audit(transaction):
            snapshot = ref.get(transaction=transaction)
            if not snapshot.exists:
                raise admin_error("notification_not_found", "Không tìm thấy thông báo.", 404)
            current_data = snapshot.to_dict() or {}
            if not _is_editable_notification(current_data):
                raise HTTPException(409, detail={"code": "notification_immutable", "message": "Only drafts or confirmed-unsent failures can be edited."})
            transaction.update(ref, updates)
            transaction.create(audit_ref, audit_data)
            return {**current_data, **updates}

        merged = update_with_audit(db.transaction())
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
    """Send a persisted notification through Firebase Cloud Messaging."""
    response.headers["Cache-Control"] = "no-store"
    now = now_utc()
    db = get_firestore_client()
    ref = db.collection(NOTIFICATIONS_COLLECTION).document(notification_id)
    audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(uuid4().hex)
    audit_data = {
        "actorUid": admin.uid,
        "action": "SEND_NOTIFICATION",
        "resourceType": NOTIFICATIONS_COLLECTION,
        "resourceId": notification_id,
        "createdAt": now,
        "description": f"Send notification - {notification_id}",
        "result": "pending",
        "auditStatus": "pending",
    }

    try:
        @google_firestore.transactional
        def begin_send(transaction):
            snapshot = ref.get(transaction=transaction)
            if not snapshot.exists:
                raise admin_error("notification_not_found", "Notification not found.", 404)
            current = snapshot.to_dict() or {}
            current_status = str(current.get("status") or "draft").strip().casefold()
            if current_status in {"pending", "sent", "partially_sent", "đã gửi"}:
                raise HTTPException(409, detail={"code": "notification_already_sent_or_pending", "message": "Notification is pending or already sent; duplicate send is blocked."})
            if current.get("retryBlocked") is True:
                raise HTTPException(409, detail={"code": "notification_delivery_uncertain", "message": "Previous delivery is uncertain; retry is blocked to prevent duplicate notifications."})
            if not (_is_draft_status(current_status) or _is_failed_status(current_status)):
                raise HTTPException(409, detail={"code": "notification_not_sendable", "message": "Notification status does not allow sending."})
            payload_bytes = len(json.dumps({
                "title": str(current.get("title") or ""),
                "body": str(current.get("content") or ""),
                "notificationId": notification_id,
                "destination": "notifications",
            }, ensure_ascii=False, separators=(",", ":")).encode("utf-8"))
            if payload_bytes > 4096:
                raise HTTPException(422, detail={"code": "notification_payload_too_large", "message": "Notification content exceeds the FCM payload limit."})
            transaction.update(ref, {"status": "pending", "sendStartedAt": now, "updatedAt": now})
            transaction.create(audit_ref, audit_data)
            return current

        current = begin_send(db.transaction())
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None
    except Exception as error:
        logger.error("Could not initialize notification send: %s", type(error).__name__)
        raise admin_unavailable() from None

    targets: list[tuple[str, list[Any], str]] = []
    success_count = 0
    failure_count = 0
    send_error = None
    delivery_uncertain = False
    try:
        targets = _device_targets(db, str(current.get("targetAudience") or ""))
        if not targets:
            send_error = "Không tìm thấy thiết bị hợp lệ của đối tượng nhận."
        else:
            success_count, failure_count = _send_fcm(
                str(current.get("title") or ""),
                str(current.get("content") or ""),
                notification_id,
                targets,
            )
            if success_count == 0:
                send_error = "FCM did not accept the message for any device."
    except Exception as error:
        logger.error("Notification push failed: %s", type(error).__name__)
        send_error = "Push delivery could not be confirmed."
        delivery_uncertain = True
        failure_count = max(failure_count, len(targets))

    if send_error:
        final_status = "failed" if success_count == 0 else "partially_sent"
    else:
        final_status = "sent" if failure_count == 0 else "partially_sent"
    finished_at = now_utc()
    final_data = {
        "status": final_status,
        "sentAt": finished_at if success_count > 0 else None,
        "updatedAt": finished_at,
        "recipientCount": len(targets),
        "successCount": success_count,
        "failureCount": failure_count,
        "lastSendError": send_error,
        "retryBlocked": delivery_uncertain,
    }
    try:
        ref.update(final_data)
    except Exception as error:
        logger.error("Notification status persistence failed after FCM: %s", type(error).__name__)
        raise HTTPException(
            503,
            detail={"code": "notification_status_persist_failed", "message": "FCM result was received but could not be saved. Check notification history before retrying."},
        ) from None

    try:
        audit_ref.update({"result": final_status, "auditStatus": "recorded", "successCount": success_count, "failureCount": failure_count})
        final_data["auditStatus"] = "recorded"
    except Exception as error:
        logger.error("Notification result audit update failed: %s", type(error).__name__)
        final_data["auditStatus"] = "pending"

    result = _snapshot_to_notification(notification_id, {**current, **final_data})
    if success_count == 0:
        raise HTTPException(
            502,
            detail={
                "code": "notification_delivery_failed",
                "message": send_error or "FCM did not accept the message for any device.",
                "status": result.status,
                "recipientCount": result.recipientCount,
                "failureCount": result.failureCount,
                "auditStatus": result.auditStatus,
            },
        )
    return result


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
        log_id = uuid4().hex
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)
        audit_data = {
            "actorUid": admin.uid,
            "action": "DELETE_NOTIFICATION",
            "resourceType": NOTIFICATIONS_COLLECTION,
            "resourceId": notification_id,
            "createdAt": now,
            "description": f"Delete notification · {notification_id}",
            "result": "success",
        }

        @google_firestore.transactional
        def delete_with_audit(transaction):
            snapshot = ref.get(transaction=transaction)
            if not snapshot.exists:
                raise admin_error("notification_not_found", "Không tìm thấy thông báo.", 404)
            current_data = snapshot.to_dict() or {}
            if not _is_draft_status(current_data.get("status")):
                raise HTTPException(409, detail={"code": "notification_immutable", "message": "Only draft notifications can be deleted."})
            transaction.delete(ref)
            transaction.create(audit_ref, audit_data)

        delete_with_audit(db.transaction())
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None

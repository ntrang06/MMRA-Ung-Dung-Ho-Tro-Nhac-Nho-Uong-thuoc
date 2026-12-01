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

# Client Router: /api/v1/feedback
router = APIRouter(
    prefix="/feedback",
    tags=["Feedback"],
)

# Admin Router: /api/v1/admin/feedback
admin_router = APIRouter(
    prefix="/admin/feedback",
    tags=["Admin"],
)

FEEDBACK_COLLECTION = "feedback"
FeedbackId = Annotated[str, Path(min_length=1, max_length=128)]


# ============================================================
# 1. SCHEMAS
# ============================================================


class FeedbackCreateInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: str = Field(min_length=1, max_length=100)
    content: str = Field(min_length=1, max_length=2000)

    @field_validator("type", "content")
    @classmethod
    def clean_text(cls, value: str) -> str:
        return value.strip()


class FeedbackStatusUpdateInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    status: str = Field(min_length=1, max_length=50)

    @field_validator("status")
    @classmethod
    def validate_status(cls, value: str) -> str:
        val = value.strip()
        allowed = {"Chờ xử lý", "Đang xử lý", "Đã xử lý"}
        if val not in allowed:
            raise ValueError(f"Trạng thái phải thuộc {allowed}")
        return val


class FeedbackResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    feedbackId: str
    userUid: str
    userEmail: str | None = None
    userName: str | None = None
    type: str
    content: str
    createdAt: datetime
    status: str
    handledAt: datetime | None = None
    handledByUid: str | None = None


class FeedbackListResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[FeedbackResponse]


# ============================================================
# 2. HELPERS
# ============================================================


def _snapshot_to_feedback(feedback_id: str, data: dict[str, Any]) -> FeedbackResponse:
    created_at = data.get("createdAt")
    if isinstance(created_at, datetime):
        if created_at.tzinfo is None:
            created_at = created_at.replace(tzinfo=timezone.utc)
    else:
        created_at = datetime.min.replace(tzinfo=timezone.utc)

    handled_at = data.get("handledAt")
    if isinstance(handled_at, datetime):
        if handled_at.tzinfo is None:
            handled_at = handled_at.replace(tzinfo=timezone.utc)

    return FeedbackResponse(
        feedbackId=feedback_id,
        userUid=str(data.get("userUid") or ""),
        userEmail=data.get("userEmail"),
        userName=data.get("userName"),
        type=str(data.get("type") or ""),
        content=str(data.get("content") or ""),
        createdAt=created_at,
        status=str(data.get("status") or "Chờ xử lý"),
        handledAt=handled_at,
        handledByUid=data.get("handledByUid"),
    )


# ============================================================
# 3. CLIENT ENDPOINTS
# ============================================================


@router.post(
    "",
    response_model=FeedbackResponse,
    status_code=status.HTTP_201_CREATED,
)
def submit_feedback(
    payload: FeedbackCreateInput,
    user: AuthenticatedUser,
    response: Response,
):
    """Gửi phản hồi từ người dùng Android/Web."""
    response.headers["Cache-Control"] = "no-store"

    feedback_id = f"FB-{uuid4().hex[:6].upper()}"
    now = now_utc()

    feedback_data = {
        "userUid": user.uid,
        "userEmail": getattr(user, "email", None),
        "userName": getattr(user, "displayName", None),
        "type": payload.type,
        "content": payload.content,
        "createdAt": now,
        "status": "Chờ xử lý",
        "handledAt": None,
        "handledByUid": None,
    }

    try:
        db = get_firestore_client()
        db.collection(FEEDBACK_COLLECTION).document(feedback_id).set(feedback_data)
    except GoogleAPICallError:
        logger.exception("Failed to save feedback to Firestore.")
        raise HTTPException(
            status_code=503,
            detail={
                "code": "feedback_unavailable",
                "message": "Ch?a l?u ???c ph?n h?i. Vui l?ng th? l?i.",
            },
        ) from None

    return FeedbackResponse(
        feedbackId=feedback_id,
        userUid=user.uid,
        userEmail=feedback_data.get("userEmail"),
        userName=feedback_data.get("userName"),
        type=payload.type,
        content=payload.content,
        createdAt=now,
        status="Chờ xử lý",
    )


# ============================================================
# 4. ADMIN ENDPOINTS
# ============================================================


@admin_router.get(
    "",
    response_model=FeedbackListResponse,
)
def list_feedback(
    admin: AdminUser,
    response: Response,
    search: Annotated[str | None, Query(max_length=100)] = None,
    status: Annotated[str | None, Query(max_length=50)] = None,
    type: Annotated[str | None, Query(max_length=100)] = None,
):
    """Admin: Liệt kê phản hồi người dùng với tìm kiếm và lọc."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        snapshots = list(db.collection(FEEDBACK_COLLECTION).stream())
    except GoogleAPICallError:
        raise admin_unavailable() from None

    items: list[FeedbackResponse] = []

    for snapshot in snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        feedback = _snapshot_to_feedback(snapshot.id, data)

        if status and feedback.status.casefold() != status.strip().casefold():
            continue
        if type and feedback.type.casefold() != type.strip().casefold():
            continue
        if search:
            needle = search.strip().casefold()
            haystack = " ".join([
                feedback.feedbackId,
                feedback.userEmail or "",
                feedback.userName or "",
                feedback.content,
            ]).casefold()
            if needle not in haystack:
                continue

        items.append(feedback)

    items.sort(key=lambda x: x.createdAt, reverse=True)
    return FeedbackListResponse(items=items)


@admin_router.get(
    "/{feedback_id}",
    response_model=FeedbackResponse,
)
def get_feedback_detail(
    feedback_id: FeedbackId,
    admin: AdminUser,
    response: Response,
):
    """Admin: Xem chi tiết phản hồi."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        snapshot = db.collection(FEEDBACK_COLLECTION).document(feedback_id).get()
        if not snapshot.exists:
            raise admin_error("feedback_not_found", "Không tìm thấy phản hồi.", 404)
        return _snapshot_to_feedback(snapshot.id, snapshot.to_dict() or {})
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None


@admin_router.patch(
    "/{feedback_id}/status",
    response_model=FeedbackResponse,
)
def update_feedback_status(
    feedback_id: FeedbackId,
    payload: FeedbackStatusUpdateInput,
    admin: AdminUser,
    response: Response,
):
    """Admin: Cập nhật trạng thái xử lý phản hồi và ghi audit log."""
    response.headers["Cache-Control"] = "no-store"
    now = now_utc()

    try:
        db = get_firestore_client()
        ref = db.collection(FEEDBACK_COLLECTION).document(feedback_id)
        snapshot = ref.get()

        if not snapshot.exists:
            raise admin_error("feedback_not_found", "Không tìm thấy phản hồi.", 404)

        current_data = snapshot.to_dict() or {}
        updates = {
            "status": payload.status,
            "handledAt": now,
            "handledByUid": admin.uid,
        }

        ref.update(updates)

        log_id = uuid4().hex
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)
        audit_ref.set({
            "actorUid": admin.uid,
            "action": f"UPDATE_FEEDBACK_STATUS_{payload.status.upper()}",
            "resourceType": FEEDBACK_COLLECTION,
            "resourceId": feedback_id,
            "createdAt": now,
        })

        merged = {**current_data, **updates}
        return _snapshot_to_feedback(feedback_id, merged)
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None

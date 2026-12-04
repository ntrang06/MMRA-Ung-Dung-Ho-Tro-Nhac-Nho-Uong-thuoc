import asyncio
import json
import logging
from datetime import datetime, timezone
from typing import Annotated, Any
from uuid import uuid4

from fastapi import APIRouter, HTTPException, Path, Query, Request, Response, status
from fastapi.responses import StreamingResponse
from firebase_admin import auth
from google.api_core.exceptions import GoogleAPICallError
from google.cloud import firestore as google_firestore
from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.api.deps import AdminUser, AuthenticatedUser
from app.api.v1.shared import (
    ADMIN_AUDIT_LOGS_COLLECTION,
    ADMIN_MEMBERS_COLLECTION,
    admin_error,
    admin_unavailable,
    get_firestore_client,
    now_utc,
)
from app.core.firebase import get_firebase_app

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
                "message": "Chưa lưu được phản hồi. Vui lòng thử lại.",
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
        updates = {
            "status": payload.status,
            "handledAt": now,
            "handledByUid": admin.uid,
        }
        log_id = uuid4().hex
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)
        audit_data = {
            "actorUid": admin.uid,
            "action": f"UPDATE_FEEDBACK_STATUS_{payload.status.upper()}",
            "resourceType": FEEDBACK_COLLECTION,
            "resourceId": feedback_id,
            "createdAt": now,
            "description": f"Update feedback status · {feedback_id}",
            "result": "success",
        }

        @google_firestore.transactional
        def update_with_audit(transaction):
            snapshot = ref.get(transaction=transaction)
            if not snapshot.exists:
                raise admin_error("feedback_not_found", "Không tìm thấy phản hồi.", 404)
            current_data = snapshot.to_dict() or {}
            transaction.update(ref, updates)
            transaction.create(audit_ref, audit_data)
            return {**current_data, **updates}

        merged = update_with_audit(db.transaction())
        return _snapshot_to_feedback(feedback_id, merged)
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None


@admin_router.get(
    "/stream",
)
async def feedback_stream(
    request: Request,
    token: Annotated[str | None, Query()] = None,
):
    """Admin SSE stream for real-time feedback updates."""
    response_headers = {
        "Cache-Control": "no-cache",
        "Connection": "keep-alive",
        "X-Accel-Buffering": "no",
    }
    auth_token = token
    if not auth_token:
        auth_header = request.headers.get("authorization")
        if auth_header and auth_header.lower().startswith("bearer "):
            auth_token = auth_header[7:].strip()

    if not auth_token:
        raise HTTPException(
            status_code=401,
            detail={"code": "unauthenticated", "message": "Vui lòng đăng nhập lại."},
        )

    try:
        firebase_app = get_firebase_app()
        claims = auth.verify_id_token(auth_token, app=firebase_app, check_revoked=True)
        uid = claims.get("uid")
        if not uid:
            raise HTTPException(
                status_code=401,
                detail={"code": "unauthenticated", "message": "Vui lòng đăng nhập lại."},
            )

        db = get_firestore_client()
        snapshot = db.collection(ADMIN_MEMBERS_COLLECTION).document(uid).get()
        data = snapshot.to_dict() if snapshot.exists else None
        if (
            not data
            or data.get("role") not in {"admin", "super_admin"}
            or data.get("status") != "active"
        ):
            raise HTTPException(
                status_code=403,
                detail={
                    "code": "permission_denied",
                    "message": "Bạn không có quyền thực hiện thao tác này.",
                },
            )
    except HTTPException:
        raise
    except Exception:
        raise HTTPException(
            status_code=401,
            detail={"code": "unauthenticated", "message": "Vui lòng đăng nhập lại."},
        )

    async def event_generator():
        yield f"event: connected\ndata: {json.dumps({'status': 'connected'})}\n\n"
        while True:
            if await request.is_disconnected():
                break
            try:
                yield f":ping\n\n"
                db = get_firestore_client()
                snapshots = list(db.collection(FEEDBACK_COLLECTION).stream())
                items = []
                for s in snapshots:
                    if not getattr(s, "exists", True):
                        continue
                    fb_data = s.to_dict() or {}
                    fb = _snapshot_to_feedback(s.id, fb_data)
                    items.append(fb.model_dump(mode="json"))
                items.sort(key=lambda x: x["createdAt"], reverse=True)
                yield f"event: feedback_update\ndata: {json.dumps({'items': items}, ensure_ascii=False)}\n\n"
            except Exception as e:
                logger.error("SSE feedback stream error: %s", type(e).__name__)
            await asyncio.sleep(5)

    return StreamingResponse(
        event_generator(),
        media_type="text/event-stream",
        headers=response_headers,
    )

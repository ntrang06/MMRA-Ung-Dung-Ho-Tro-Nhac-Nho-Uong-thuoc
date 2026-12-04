
import hashlib
import logging
import secrets
from datetime import datetime, timedelta, timezone
from typing import Annotated

from fastapi import (
    APIRouter,
    HTTPException,
    Path,
    Response,
    status,
)
from firebase_admin import auth as firebase_auth
from firebase_admin import firestore
from google.api_core.exceptions import GoogleAPICallError
from google.cloud import firestore as google_firestore
from google.cloud.firestore_v1.base_query import FieldFilter
from pydantic import BaseModel, ConfigDict, Field

from app.api.deps import AuthenticatedUser
from app.core.firebase import get_firebase_app


logger = logging.getLogger(__name__)

router = APIRouter(
    prefix="/family",
    tags=["Family"],
)

INVITE_TTL_HOURS = 24

LinkId = Annotated[
    str,
    Path(pattern=r"^[0-9a-f]{64}$"),
]

InvitationId = Annotated[
    str,
    Path(pattern=r"^[0-9a-f]{64}$"),
]


# ============================================================
# SCHEMAS
# ============================================================

class AcceptInvitationRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    code: str = Field(
        min_length=32,
        max_length=128,
        pattern=r"^[0-9a-fA-F]+$",
    )


    shareMedicineDetails: bool = False


class InvitationResponse(BaseModel):
    invitationId: str
    code: str
    expiresAt: datetime


class InvitationActionResponse(BaseModel):
    invitationId: str
    status: str


class AcceptInvitationResponse(BaseModel):
    linkId: str
    status: str


class FamilyPermissions(BaseModel):
    model_config = ConfigDict(extra="forbid")

    viewSchedule: bool = False
    viewDoseStatus: bool = False
    receiveMissedDoseAlerts: bool = False


class FamilyMemberResponse(BaseModel):
    linkId: str
    role: str
    memberUid: str
    status: str
    permissions: FamilyPermissions
    memberDisplayName: str | None = None
    memberAvatarUrl: str | None = None


class FamilyMembersResponse(BaseModel):
    items: list[FamilyMemberResponse]


class FamilyLinkResponse(BaseModel):
    linkId: str
    status: str


class FamilyPermissionsResponse(BaseModel):
    linkId: str
    status: str
    permissions: FamilyPermissions


# ============================================================
# HELPERS
# ============================================================

def get_firestore_client():
    return firestore.client(
        app=get_firebase_app()
    )


def now_utc() -> datetime:
    return datetime.now(timezone.utc)


def invite_hash(code: str) -> str:
    return hashlib.sha256(
        code.upper().encode("ascii")
    ).hexdigest()


def generate_invite_code() -> str:
    return secrets.token_hex(16).upper()


def family_link_id(
    owner_uid: str,
    caregiver_uid: str,
) -> str:
    return hashlib.sha256(
        f"{owner_uid}:{caregiver_uid}".encode("utf-8")
    ).hexdigest()


def family_error(
    code: str,
    message: str,
    http_status: int,
) -> HTTPException:
    return HTTPException(
        status_code=http_status,
        detail={
            "code": code,
            "message": message,
        },
    )


def unavailable() -> HTTPException:
    logger.exception(
        "Family Firestore operation failed."
    )

    return family_error(
        "family_unavailable",
        "Dịch vụ Family tạm thời không khả dụng.",
        503,
    )


def is_invitation_expired(
    expires_at: datetime,
    now: datetime,
) -> bool:
    if not isinstance(expires_at, datetime):
        return True

    if expires_at.tzinfo is None:
        return True

    return expires_at <= now


MAX_MEMBER_AVATAR_URL_LENGTH = 250_000


def _sanitize_avatar_url(value) -> str | None:
    if not isinstance(value, str):
        return None
    trimmed = value.strip()
    if not trimmed or len(trimmed) > MAX_MEMBER_AVATAR_URL_LENGTH:
        return None
    lower = trimmed.lower()
    if (
        lower.startswith("https://")
        or lower.startswith("http://")
        or lower.startswith("data:image/")
    ):
        return trimmed
    return None


def _resolve_member_profile(
    db,
    member_uid: str,
) -> tuple[str | None, str | None]:
    display_name: str | None = None
    avatar_url: str | None = None

    try:
        user_snapshot = (
            db.collection("users")
            .document(member_uid)
            .get()
        )
        if getattr(user_snapshot, "exists", False):
            user_data = user_snapshot.to_dict() or {}
            raw_name = user_data.get("displayName")
            if isinstance(raw_name, str) and raw_name.strip():
                display_name = raw_name.strip()
            avatar_url = _sanitize_avatar_url(
                user_data.get("avatarUrl")
            )
    except Exception:
        logger.debug(
            "Unable to read Firestore profile for family member.",
            exc_info=True,
        )

    if display_name is None or avatar_url is None:
        try:
            auth_user = firebase_auth.get_user(
                member_uid,
                app=get_firebase_app(),
            )
            if display_name is None:
                raw_auth_name = getattr(
                    auth_user,
                    "display_name",
                    None,
                )
                if (
                    isinstance(raw_auth_name, str)
                    and raw_auth_name.strip()
                ):
                    display_name = raw_auth_name.strip()
            if avatar_url is None:
                avatar_url = _sanitize_avatar_url(
                    getattr(auth_user, "photo_url", None)
                )
        except Exception:
            logger.debug(
                "Unable to read Firebase Auth profile for family member.",
                exc_info=True,
            )

    return display_name, avatar_url


def snapshot_to_member(
    snapshot,
    current_uid: str,
) -> FamilyMemberResponse | None:
    if not snapshot.exists:
        return None

    data = snapshot.to_dict() or {}

    if data.get("status") != "active":
        return None

    owner_uid = data.get("ownerUid")
    caregiver_uid = data.get("caregiverUid")

    if current_uid == owner_uid:
        role = "owner"
        member_uid = caregiver_uid

    elif current_uid == caregiver_uid:
        role = "caregiver"
        member_uid = owner_uid

    else:
        return None

    if (
        not isinstance(member_uid, str)
        or not member_uid
        or "/" in member_uid
    ):
        return None

    permissions = FamilyPermissions.model_validate(
        data.get("permissions") or {}
    )

    return FamilyMemberResponse(
        linkId=snapshot.id,
        role=role,
        memberUid=member_uid,
        status="active",
        permissions=permissions,
    )


def get_active_link(
    transaction,
    reference,
    current_uid: str,
):
    snapshot = reference.get(
        transaction=transaction
    )

    if not snapshot.exists:
        raise family_error(
            "family_not_found",
            "Không tìm thấy liên kết Family.",
            404,
        )

    data = snapshot.to_dict() or {}

    if data.get("status") != "active":
        raise family_error(
            "family_not_found",
            "Không tìm thấy liên kết Family.",
            404,
        )

    if current_uid not in {
        data.get("ownerUid"),
        data.get("caregiverUid"),
    }:
        raise family_error(
            "family_not_found",
            "Không tìm thấy liên kết Family.",
            404,
        )

    return data


# ============================================================
# CREATE INVITATION
# Người tạo mã = CAREGIVER
# ============================================================

@router.post(
    "/invitations",
    response_model=InvitationResponse,
    status_code=status.HTTP_201_CREATED,
)
def create_invitation(
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    now = now_utc()

    expires_at = now + timedelta(
        hours=INVITE_TTL_HOURS
    )

    code = generate_invite_code()
    invitation_id = invite_hash(code)

    try:
        db = get_firestore_client()

        reference = (
            db.collection("familyInvitations")
            .document(invitation_id)
        )

        reference.create({
            # Giữ ownerUid để tương thích
            # với cấu trúc lời mời hiện có.
            # Đây là UID người tạo lời mời,
            # không phải chủ sở hữu lịch.
            "ownerUid": user.uid,
            "inviterUid": user.uid,
            "inviterRole": "caregiver",
            "inviteCodeHash": invitation_id,
            "status": "pending",
            "createdAt": now,
            "expiresAt": expires_at,
            "acceptedByUid": None,
        })

    except GoogleAPICallError:
        raise unavailable() from None

    return InvitationResponse(
        invitationId=invitation_id,
        code=code,
        expiresAt=expires_at,
    )


# ============================================================
# ACCEPT INVITATION
# Người nhập mã = OWNER (người được chăm sóc)
# ============================================================

@router.post(
    "/invitations/accept",
    response_model=AcceptInvitationResponse,
)
def accept_invitation(
    payload: AcceptInvitationRequest,
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    invitation_id = invite_hash(
        payload.code
    )

    try:
        db = get_firestore_client()

        invitation_ref = (
            db.collection("familyInvitations")
            .document(invitation_id)
        )

        @google_firestore.transactional
        def accept(transaction):
            invitation_snapshot = invitation_ref.get(
                transaction=transaction
            )

            if not invitation_snapshot.exists:
                raise family_error(
                    "invitation_invalid",
                    "Mã mời không hợp lệ.",
                    400,
                )

            invitation = (
                invitation_snapshot.to_dict() or {}
            )

            if invitation.get("status") != "pending":
                raise family_error(
                    "invitation_unavailable",
                    "Mã mời đã được sử dụng hoặc thu hồi.",
                    409,
                )

            now = now_utc()

            if is_invitation_expired(
                invitation.get("expiresAt"),
                now,
            ):
                raise family_error(
                    "invitation_expired",
                    "Mã mời đã hết hạn.",
                    400,
                )

            caregiver_uid = invitation.get(
                "inviterUid",
                invitation.get("ownerUid"),
            )

            if (
                not isinstance(caregiver_uid, str)
                or not caregiver_uid
                or "/" in caregiver_uid
            ):
                raise family_error(
                    "invitation_invalid",
                    "Lời mời không hợp lệ.",
                    400,
                )

            if caregiver_uid == user.uid:
                raise family_error(
                    "self_invitation",
                    "Không thể tự liên kết với chính mình.",
                    400,
                )

            # AB là người nhận và sở hữu lịch.
            owner_uid = user.uid

            # VS là người tạo lời mời và chăm sóc.
            link_id = family_link_id(
                owner_uid,
                caregiver_uid,
            )

            reverse_link_id = family_link_id(
                caregiver_uid,
                owner_uid,
            )

            link_ref = (
                db.collection("familyLinks")
                .document(link_id)
            )

            reverse_ref = (
                db.collection("familyLinks")
                .document(reverse_link_id)
            )

            # Đọc toàn bộ trước khi ghi trong transaction.
            link_snapshot = link_ref.get(
                transaction=transaction
            )

            reverse_snapshot = reverse_ref.get(
                transaction=transaction
            )

            if (
                link_snapshot.exists
                and (
                    link_snapshot.to_dict() or {}
                ).get("status") == "active"
            ):
                raise family_error(
                    "family_already_linked",
                    "Hai tài khoản đã được liên kết.",
                    409,
                )

            if (
                reverse_link_id != link_id
                and reverse_snapshot.exists
                and (
                    reverse_snapshot.to_dict() or {}
                ).get("status") == "active"
            ):
                raise family_error(
                    "family_already_linked",
                    "Đã tồn tại liên kết với vai trò ngược. "
                    "Hãy hủy liên kết cũ trước.",
                    409,
                )

            # Quyền được cấp khi AB đã xác nhận
            # đồng ý chia sẻ trên màn nhập mã.
            permissions = FamilyPermissions(
                viewSchedule=True,
                viewDoseStatus=True,
                receiveMissedDoseAlerts=True,
            )

            link_data = {
                "ownerUid": owner_uid,
                "caregiverUid": caregiver_uid,
                "status": "active",
                "permissions": permissions.model_dump(),
                "shareMedicineDetails": payload.shareMedicineDetails,
                "createdAt": now,
                "updatedAt": now,
            }

            if link_snapshot.exists:
                transaction.set(
                    link_ref,
                    link_data,
                )
            else:
                transaction.create(
                    link_ref,
                    link_data,
                )

            transaction.update(
                invitation_ref,
                {
                    "status": "accepted",
                    "acceptedByUid": owner_uid,
                    "acceptedAt": now,
                    "updatedAt": now,
                },
            )

            return link_id

        link_id = accept(
            db.transaction()
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise unavailable() from None

    return AcceptInvitationResponse(
        linkId=link_id,
        status="active",
    )


# ============================================================
# HELPER: DECLINE / CANCEL INVITATION
# ============================================================

def revoke_pending_invitation(
    db,
    invitation_ref,
    invitation_id: str,
    actor_uid: str,
    require_creator: bool,
) -> InvitationActionResponse:

    @google_firestore.transactional
    def revoke(transaction):
        snapshot = invitation_ref.get(
            transaction=transaction
        )

        if not snapshot.exists:
            raise family_error(
                "invitation_not_found",
                "Không tìm thấy lời mời.",
                404,
            )

        data = snapshot.to_dict() or {}

        creator_uid = data.get(
            "inviterUid",
            data.get("ownerUid"),
        )

        if (
            not isinstance(creator_uid, str)
            or not creator_uid
            or "/" in creator_uid
        ):
            raise family_error(
                "invitation_invalid",
                "Lời mời không hợp lệ.",
                400,
            )

        if require_creator:
            if creator_uid != actor_uid:
                raise family_error(
                    "permission_denied",
                    "Chỉ người tạo lời mời mới được hủy.",
                    403,
                )

        elif creator_uid == actor_uid:
            raise family_error(
                "self_invitation",
                "Không thể tự từ chối lời mời.",
                400,
            )

        if data.get("status") != "pending":
            raise family_error(
                "invitation_unavailable",
                "Lời mời không còn hiệu lực.",
                409,
            )

        now = now_utc()

        if is_invitation_expired(
            data.get("expiresAt"),
            now,
        ):
            transaction.update(
                invitation_ref,
                {
                    "status": "expired",
                    "updatedAt": now,
                },
            )

            return "expired"

        transaction.update(
            invitation_ref,
            {
                "status": "revoked",
                "revokedByUid": actor_uid,
                "revokedAt": now,
                "updatedAt": now,
            },
        )

        return "revoked"

    # Đã sửa lỗi FakeDocRef._client.
    result = revoke(
        db.transaction()
    )

    if result == "expired":
        raise family_error(
            "invitation_expired",
            "Mã mời đã hết hạn.",
            400,
        )

    return InvitationActionResponse(
        invitationId=invitation_id,
        status="revoked",
    )


# ============================================================
# DECLINE INVITATION
# ============================================================

@router.post(
    "/invitations/decline",
    response_model=InvitationActionResponse,
)
def decline_invitation(
    payload: AcceptInvitationRequest,
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    invitation_id = invite_hash(
        payload.code
    )

    try:
        db = get_firestore_client()

        ref = (
            db.collection("familyInvitations")
            .document(invitation_id)
        )

        return revoke_pending_invitation(
            db,
            ref,
            invitation_id,
            user.uid,
            require_creator=False,
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise unavailable() from None


# ============================================================
# CANCEL INVITATION
# ============================================================

@router.delete(
    "/invitations/{invitation_id}",
    response_model=InvitationActionResponse,
)
def cancel_invitation(
    invitation_id: InvitationId,
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()

        ref = (
            db.collection("familyInvitations")
            .document(invitation_id)
        )

        return revoke_pending_invitation(
            db,
            ref,
            invitation_id,
            user.uid,
            require_creator=True,
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise unavailable() from None


# ============================================================
# GET FAMILY MEMBERS
# ============================================================

@router.get(
    "/members",
    response_model=FamilyMembersResponse,
)
def list_family_members(
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        collection = db.collection("familyLinks")

        owned = collection.where(
            filter=FieldFilter(
                "ownerUid",
                "==",
                user.uid,
            )
        ).stream()

        caring = collection.where(
            filter=FieldFilter(
                "caregiverUid",
                "==",
                user.uid,
            )
        ).stream()

        members_by_id = {}
        profile_cache: dict[
            str,
            tuple[str | None, str | None],
        ] = {}

        for snapshot in list(owned) + list(caring):
            member = snapshot_to_member(
                snapshot,
                user.uid,
            )

            if member is not None:
                if member.memberUid not in profile_cache:
                    profile_cache[member.memberUid] = (
                        _resolve_member_profile(
                            db,
                            member.memberUid,
                        )
                    )
                display_name, avatar_url = profile_cache[
                    member.memberUid
                ]
                members_by_id[member.linkId] = (
                    member.model_copy(
                        update={
                            "memberDisplayName": display_name,
                            "memberAvatarUrl": avatar_url,
                        }
                    )
                )

        return FamilyMembersResponse(
            items=sorted(
                members_by_id.values(),
                key=lambda member: member.linkId,
            )
        )

    except GoogleAPICallError:
        raise unavailable() from None


# ============================================================
# UPDATE PERMISSIONS
# Giữ API để AB có thể thu hồi quyền về sau.
# ============================================================

@router.put(
    "/members/{link_id}/permissions",
    response_model=FamilyPermissionsResponse,
)
def update_family_permissions(
    link_id: LinkId,
    payload: FamilyPermissions,
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()

        reference = (
            db.collection("familyLinks")
            .document(link_id)
        )

        @google_firestore.transactional
        def update(transaction):
            data = get_active_link(
                transaction,
                reference,
                user.uid,
            )

            if data.get("ownerUid") != user.uid:
                raise family_error(
                    "permission_denied",
                    "Chỉ chủ sở hữu lịch được thay đổi quyền.",
                    403,
                )

            now = now_utc()

            transaction.update(
                reference,
                {
                    "permissions": payload.model_dump(),
                    "updatedAt": now,
                },
            )

            return FamilyPermissionsResponse(
                linkId=link_id,
                status="active",
                permissions=payload,
            )

        return update(
            db.transaction()
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise unavailable() from None


# ============================================================
# REVOKE FAMILY LINK
# ============================================================

@router.delete(
    "/members/{link_id}",
    response_model=FamilyLinkResponse,
)
def revoke_family_link(
    link_id: LinkId,
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()

        reference = (
            db.collection("familyLinks")
            .document(link_id)
        )

        @google_firestore.transactional
        def revoke(transaction):
            get_active_link(
                transaction,
                reference,
                user.uid,
            )

            now = now_utc()

            transaction.update(
                reference,
                {
                    "status": "revoked",
                    "permissions": (
                        FamilyPermissions().model_dump()
                    ),
                    "revokedByUid": user.uid,
                    "revokedAt": now,
                    "updatedAt": now,
                },
            )

            return FamilyLinkResponse(
                linkId=link_id,
                status="revoked",
            )

        result = revoke(
            db.transaction()
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise unavailable() from None

    return result

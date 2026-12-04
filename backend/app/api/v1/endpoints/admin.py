import logging
from datetime import datetime, timezone
from typing import Annotated, Any
from uuid import uuid4

from fastapi import (
    APIRouter,
    HTTPException,
    Path,
    Query,
    Response,
    status,
)
from firebase_admin import auth as firebase_auth
from google.api_core.exceptions import GoogleAPICallError
from google.cloud import firestore as google_firestore
from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    field_validator,
    model_validator,
)

from app.api.deps import AdminUser
from app.core.config import get_settings
from app.api.v1.shared import (
    ADMIN_AUDIT_LOGS_COLLECTION,
    admin_error,
    admin_unavailable,
    get_firestore_client,
    is_admin_role_management_audit,
    now_utc,
)


logger = logging.getLogger(__name__)

router = APIRouter(
    prefix="/admin",
    tags=["Admin"],
)

MEDICINE_CATALOG_COLLECTION = "medicineCatalog"

CatalogId = Annotated[
    str,
    Path(
        min_length=1,
        max_length=128,
        pattern=r"^[A-Za-z0-9_-]+$",
    ),
]


# ============================================================
# 1. SCHEMAS
# ============================================================


class AdminMeResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    uid: str
    isAdmin: bool
    role: str
    isSuperAdmin: bool


class AdminSummaryResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    totalMedicines: int
    activeMedicines: int
    inactiveMedicines: int
    totalAuditLogs: int
    apiStatus: str = "healthy"


class CatalogMedicineInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1, max_length=200)
    activeIngredient: str = Field(default="", max_length=500)
    strength: str = Field(default="", max_length=100)
    dosageForm: str = Field(default="", max_length=100)
    source: str = Field(default="admin", max_length=100)
    manufacturer: str = Field(default="", max_length=200)

    @field_validator("name", "activeIngredient", "strength", "dosageForm", "source", "manufacturer")
    @classmethod
    def strip_text(cls, value: str) -> str:
        return value.strip()

    @field_validator("name")
    @classmethod
    def validate_name(cls, value: str) -> str:
        if not value:
            raise ValueError("Tên thuốc không được để trống.")
        return value

    @field_validator("source")
    @classmethod
    def normalize_source(cls, value: str) -> str:
        return value or "admin"


class CatalogMedicineUpdateInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str | None = Field(default=None, min_length=1, max_length=200)
    activeIngredient: str | None = Field(default=None, max_length=500)
    strength: str | None = Field(default=None, max_length=100)
    dosageForm: str | None = Field(default=None, max_length=100)
    source: str | None = Field(default=None, max_length=100)
    manufacturer: str | None = Field(default=None, max_length=200)
    active: bool | None = None

    @field_validator("name", "activeIngredient", "strength", "dosageForm", "source", "manufacturer")
    @classmethod
    def strip_optional_text(cls, value: str | None) -> str | None:
        if value is None:
            return None
        return value.strip()

    @field_validator("name")
    @classmethod
    def validate_optional_name(cls, value: str | None) -> str | None:
        if value is not None and not value:
            raise ValueError("Tên thuốc không được để trống.")
        return value

    @field_validator("source")
    @classmethod
    def validate_optional_source(cls, value: str | None) -> str | None:
        if value is not None and not value:
            raise ValueError("Nguồn thuốc không được để trống.")
        return value

    @model_validator(mode="after")
    def ensure_at_least_one_field(self):
        if (
            self.name is None
            and self.activeIngredient is None
            and self.strength is None
            and self.dosageForm is None
            and self.source is None
            and self.manufacturer is None
            and self.active is None
        ):
            raise ValueError("Cần ít nhất một trường để cập nhật.")
        return self


class CatalogMedicineResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    catalogId: str
    name: str
    activeIngredient: str = ""
    strength: str
    dosageForm: str
    source: str
    sourceSystem: str = "manual"
    sourceRecordId: str | None = None
    sourceUpdatedAt: datetime | None = None
    importedAt: datetime | None = None
    sourceMetadata: dict[str, Any] = Field(default_factory=dict)
    manufacturer: str = ""
    fieldOverrides: list[str] = Field(default_factory=list)
    duplicateReviewStatus: str = "clear"
    duplicateReviewReason: str | None = None
    possibleDuplicateCatalogIds: list[str] = Field(default_factory=list)
    active: bool
    createdAt: datetime
    updatedAt: datetime
    updatedByUid: str


class AdminMedicinesResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[CatalogMedicineResponse]
    total: int = 0
    page: int = 1
    pageSize: int = 50


class AdminAuditLogResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    logId: str
    actorUid: str
    action: str
    resourceType: str
    resourceId: str
    createdAt: datetime
    description: str = ""
    result: str = "success"


class AdminAuditLogsResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[AdminAuditLogResponse]
    total: int = 0
    limit: int = 50
    offset: int = 0


# ============================================================
# 2. HELPERS
# ============================================================


def _normalize_timestamp(value: Any, fallback: datetime | None = None) -> datetime:
    if isinstance(value, datetime):
        if value.tzinfo is None:
            return value.replace(tzinfo=timezone.utc)
        return value
    if isinstance(value, str):
        try:
            parsed = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
            return parsed.replace(tzinfo=timezone.utc) if parsed.tzinfo is None else parsed
        except ValueError:
            pass
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        try:
            ts = float(value)
            if ts > 1e11:
                ts = ts / 1000.0
            return datetime.fromtimestamp(ts, tz=timezone.utc)
        except (OverflowError, OSError, ValueError):
            pass
    return fallback or datetime.min.replace(tzinfo=timezone.utc)


def _snapshot_to_catalog_medicine(
    catalog_id: str,
    data: dict[str, Any],
) -> CatalogMedicineResponse:
    created_at = _normalize_timestamp(data.get("createdAt"))
    updated_at = _normalize_timestamp(data.get("updatedAt"), created_at)
    return CatalogMedicineResponse(
        catalogId=catalog_id,
        name=str(data.get("name") or ""),
        activeIngredient=str(data.get("activeIngredient") or ""),
        strength=str(data.get("strength") or ""),
        dosageForm=str(data.get("dosageForm") or ""),
        source=str(data.get("source") or ""),
        sourceSystem=str(data.get("sourceSystem") or "manual"),
        sourceRecordId=str(data.get("sourceRecordId") or "") or None,
        sourceUpdatedAt=data.get("sourceUpdatedAt") if isinstance(data.get("sourceUpdatedAt"), datetime) else None,
        importedAt=data.get("importedAt") if isinstance(data.get("importedAt"), datetime) else None,
        sourceMetadata=data.get("sourceMetadata") if isinstance(data.get("sourceMetadata"), dict) else {},
        manufacturer=str(data.get("manufacturer") or ""),
        fieldOverrides=sorted({str(value) for value in data.get("fieldOverrides", []) if isinstance(value, str)}),
        duplicateReviewStatus=str(data.get("duplicateReviewStatus") or "clear"),
        duplicateReviewReason=str(data.get("duplicateReviewReason") or "") or None,
        possibleDuplicateCatalogIds=[str(value) for value in data.get("possibleDuplicateCatalogIds", []) if isinstance(value, str)],
        active=bool(data.get("active", True)),
        createdAt=created_at,
        updatedAt=updated_at,
        updatedByUid=str(data.get("updatedByUid") or ""),
    )


def _snapshot_to_audit_log(
    log_id: str,
    data: dict[str, Any],
) -> AdminAuditLogResponse:
    action = str(data.get("action") or "")
    resource_type = str(data.get("resourceType") or "")
    resource_id = str(data.get("resourceId") or data.get("targetUid") or "")
    if is_admin_role_management_audit(data):
        resource_type = resource_type or "adminMembers"
    description = str(data.get("description") or "")
    if not description and is_admin_role_management_audit(data):
        description = f"{action.replace('_', ' ').lower()} · {resource_id}".strip(" ·")
    return AdminAuditLogResponse(
        logId=log_id,
        actorUid=str(data.get("actorUid") or ""),
        action=action,
        resourceType=resource_type,
        resourceId=resource_id,
        createdAt=_normalize_timestamp(data.get("createdAt")),
        description=description,
        result=str(data.get("result") or "success"),
    )


def _visible_audit_logs(db: Any, admin: Any) -> list[AdminAuditLogResponse]:
    snapshots = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).stream()
    logs = []
    for snapshot in snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        if not admin.is_super_admin and is_admin_role_management_audit(data):
            continue
        logs.append(_snapshot_to_audit_log(snapshot.id, data))
    logs.sort(key=lambda log: (log.createdAt, log.logId), reverse=True)
    return logs


def _build_audit_log_data(
    actor_uid: str,
    action: str,
    resource_id: str,
    created_at: datetime,
) -> dict[str, Any]:
    return {
        "actorUid": actor_uid,
        "action": action,
        "resourceType": MEDICINE_CATALOG_COLLECTION,
        "resourceId": resource_id,
        "createdAt": created_at,
        "description": f"{action.replace('_', ' ').title()} · {resource_id}",
        "result": "success",
    }


def _matches_search(
    medicine: CatalogMedicineResponse,
    search: str | None,
) -> bool:
    if not search:
        return True
    needle = search.strip().casefold()
    if not needle:
        return True
    haystack = " ".join(
        [
            medicine.name,
            medicine.activeIngredient,
            medicine.strength,
            medicine.dosageForm,
            medicine.source,
            medicine.sourceSystem,
            medicine.sourceRecordId or "",
            medicine.manufacturer,
        ]
    ).casefold()
    return needle in haystack


# ============================================================
# 3. W01 - TÀI KHOẢN ADMIN
# ============================================================


@router.get(
    "/me",
    response_model=AdminMeResponse,
)
def get_admin_profile(
    admin: AdminUser,
    response: Response,
):
    """W01: Xác minh tài khoản có quyền Admin hợp lệ."""
    response.headers["Cache-Control"] = "no-store"
    return AdminMeResponse(
        uid=admin.uid,
        isAdmin=admin.is_admin,
        role=admin.role or "admin",
        isSuperAdmin=admin.is_super_admin,
    )


# ============================================================
# 4. W02 - DASHBOARD TỔNG QUAN HỆ THỐNG
# ============================================================


@router.get(
    "/summary",
    response_model=AdminSummaryResponse,
)
def get_admin_summary(
    admin: AdminUser,
    response: Response,
):
    """W02: Trả về thống kê danh mục thuốc và nhật ký quản trị."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        medicine_snapshots = list(
            db.collection(MEDICINE_CATALOG_COLLECTION).stream()
        )
        audit_logs = _visible_audit_logs(db, admin)
    except GoogleAPICallError:
        raise admin_unavailable() from None

    total_medicines = 0
    active_medicines = 0

    for snapshot in medicine_snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        total_medicines += 1
        if data.get("active", True) is True:
            active_medicines += 1

    total_audit_logs = len(audit_logs)

    return AdminSummaryResponse(
        totalMedicines=total_medicines,
        activeMedicines=active_medicines,
        inactiveMedicines=total_medicines - active_medicines,
        totalAuditLogs=total_audit_logs,
        apiStatus="healthy",
    )


# ============================================================
# 5. W03 - DANH SÁCH & TÌM KIẾM DANH MỤC THUỐC
# ============================================================


@router.get(
    "/medicines",
    response_model=AdminMedicinesResponse,
)
def list_catalog_medicines(
    admin: AdminUser,
    response: Response,
    search: Annotated[
        str | None,
        Query(max_length=100),
    ] = None,
    active: Annotated[
        bool | None,
        Query(),
    ] = None,
    page: Annotated[int, Query(ge=1)] = 1,
    page_size: Annotated[int, Query(ge=1, le=100, alias="pageSize")] = 50,
    source_system: Annotated[str | None, Query(max_length=40, alias="sourceSystem")] = None,
    review_status: Annotated[str | None, Query(max_length=40, alias="reviewStatus")] = None,
):
    """W03: Tìm kiếm và liệt kê danh mục thuốc dùng chung."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        snapshots = list(
            db.collection(MEDICINE_CATALOG_COLLECTION).stream()
        )
    except GoogleAPICallError:
        raise admin_unavailable() from None

    items: list[CatalogMedicineResponse] = []

    for snapshot in snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        medicine = _snapshot_to_catalog_medicine(snapshot.id, data)

        if active is not None and medicine.active is not active:
            continue
        if source_system is not None and medicine.sourceSystem != source_system:
            continue
        if review_status is not None and medicine.duplicateReviewStatus != review_status:
            continue
        if not _matches_search(medicine, search):
            continue

        items.append(medicine)

    items.sort(key=lambda item: (item.name.casefold(), item.catalogId))

    total = len(items)
    start = (page - 1) * page_size
    return AdminMedicinesResponse(items=items[start : start + page_size], total=total, page=page, pageSize=page_size)


# ============================================================
# 6. W04 - THÊM THUỐC VÀO DANH MỤC
# ============================================================


@router.post(
    "/medicines",
    response_model=CatalogMedicineResponse,
    status_code=status.HTTP_201_CREATED,
)
def create_catalog_medicine(
    payload: CatalogMedicineInput,
    admin: AdminUser,
    response: Response,
):
    """W04: Tạo thuốc mới trong danh mục dùng chung và ghi audit log."""
    response.headers["Cache-Control"] = "no-store"

    catalog_id = uuid4().hex
    log_id = uuid4().hex
    now = now_utc()

    medicine_data = {
        "name": payload.name,
        "activeIngredient": payload.activeIngredient,
        "strength": payload.strength,
        "dosageForm": payload.dosageForm,
        "source": payload.source,
        "sourceSystem": "manual",
        "sourceRecordId": None,
        "sourceUpdatedAt": None,
        "importedAt": None,
        "sourceMetadata": {},
        "manufacturer": payload.manufacturer,
        "fieldOverrides": [],
        "duplicateReviewStatus": "clear",
        "duplicateReviewReason": None,
        "possibleDuplicateCatalogIds": [],
        "active": True,
        "createdAt": now,
        "updatedAt": now,
        "updatedByUid": admin.uid,
    }
    audit_data = _build_audit_log_data(
        actor_uid=admin.uid,
        action="CREATE_MEDICINE",
        resource_id=catalog_id,
        created_at=now,
    )

    try:
        db = get_firestore_client()
        medicine_ref = db.collection(MEDICINE_CATALOG_COLLECTION).document(
            catalog_id
        )
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)

        @google_firestore.transactional
        def create_with_audit(transaction):
            transaction.create(medicine_ref, medicine_data)
            transaction.create(audit_ref, audit_data)

        create_with_audit(db.transaction())
    except GoogleAPICallError:
        raise admin_unavailable() from None

    return _snapshot_to_catalog_medicine(catalog_id, medicine_data)


# ============================================================
# 7. W05 - CẬP NHẬT THUỐC TRONG DANH MỤC
# ============================================================


@router.put(
    "/medicines/{catalog_id}",
    response_model=CatalogMedicineResponse,
)
def update_catalog_medicine(
    catalog_id: CatalogId,
    payload: CatalogMedicineUpdateInput,
    admin: AdminUser,
    response: Response,
):
    """W05: Cập nhật thông tin thuốc trong danh mục dùng chung và ghi audit log."""
    response.headers["Cache-Control"] = "no-store"

    log_id = uuid4().hex
    now = now_utc()

    try:
        db = get_firestore_client()
        medicine_ref = db.collection(MEDICINE_CATALOG_COLLECTION).document(
            catalog_id
        )
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)

        @google_firestore.transactional
        def update_with_audit(transaction):
            snapshot = medicine_ref.get(transaction=transaction)

            if not snapshot.exists:
                raise admin_error(
                    "catalog_medicine_not_found",
                    "Không tìm thấy thuốc trong danh mục.",
                    404,
                )

            current_data = snapshot.to_dict() or {}
            updates: dict[str, Any] = {
                "updatedAt": now,
                "updatedByUid": admin.uid,
            }
            overridden_fields = set(current_data.get("fieldOverrides") or [])
            for field_name in ("name", "activeIngredient", "strength", "dosageForm", "source", "manufacturer", "active"):
                field_value = getattr(payload, field_name)
                if field_value is not None:
                    updates[field_name] = field_value
                    current_value = current_data.get(
                        field_name,
                        True if field_name == "active" else "",
                    )
                    if current_value != field_value:
                        overridden_fields.add(field_name)
            updates["fieldOverrides"] = sorted(overridden_fields)

            merged_data = {**current_data, **updates}
            transaction.update(medicine_ref, updates)
            transaction.create(
                audit_ref,
                _build_audit_log_data(
                    actor_uid=admin.uid,
                    action="UPDATE_MEDICINE",
                    resource_id=catalog_id,
                    created_at=now,
                ),
            )
            return merged_data

        updated_data = update_with_audit(db.transaction())
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None

    return _snapshot_to_catalog_medicine(catalog_id, updated_data)


# ============================================================
# 8. W06 - ẨN THUỐC KHỎI DANH MỤC (SOFT DELETE)
# ============================================================


@router.delete(
    "/medicines/{catalog_id}",
    response_model=CatalogMedicineResponse,
)
def hide_catalog_medicine(
    catalog_id: CatalogId,
    admin: AdminUser,
    response: Response,
):
    """W06: Ẩn mềm thuốc trong danh mục (active = false) và ghi audit log."""
    response.headers["Cache-Control"] = "no-store"

    log_id = uuid4().hex
    now = now_utc()

    try:
        db = get_firestore_client()
        medicine_ref = db.collection(MEDICINE_CATALOG_COLLECTION).document(
            catalog_id
        )
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)

        @google_firestore.transactional
        def hide_with_audit(transaction):
            snapshot = medicine_ref.get(transaction=transaction)

            if not snapshot.exists:
                raise admin_error(
                    "catalog_medicine_not_found",
                    "Không tìm thấy thuốc trong danh mục.",
                    404,
                )

            current_data = snapshot.to_dict() or {}
            overridden_fields = set(current_data.get("fieldOverrides") or [])
            overridden_fields.add("active")
            updates = {
                "active": False,
                "fieldOverrides": sorted(overridden_fields),
                "updatedAt": now,
                "updatedByUid": admin.uid,
            }
            merged_data = {**current_data, **updates}

            transaction.update(medicine_ref, updates)
            transaction.create(
                audit_ref,
                _build_audit_log_data(
                    actor_uid=admin.uid,
                    action="HIDE_MEDICINE",
                    resource_id=catalog_id,
                    created_at=now,
                ),
            )
            return merged_data

        hidden_data = hide_with_audit(db.transaction())
    except HTTPException:
        raise
    except GoogleAPICallError:
        raise admin_unavailable() from None

    return _snapshot_to_catalog_medicine(catalog_id, hidden_data)


# ============================================================
# 9. W07 - NHẬT KÝ QUẢN TRỊ
# ============================================================


@router.get(
    "/audit-logs",
    response_model=AdminAuditLogsResponse,
)
def list_admin_audit_logs(
    admin: AdminUser,
    response: Response,
    limit: Annotated[
        int,
        Query(ge=1, le=200),
    ] = 50,
    offset: Annotated[int, Query(ge=0, le=100000)] = 0,
):
    """W07: Lấy danh sách nhật ký thao tác của quản trị viên."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        logs = _visible_audit_logs(db, admin)
    except GoogleAPICallError:
        raise admin_unavailable() from None

    return AdminAuditLogsResponse(
        items=logs[offset : offset + limit],
        total=len(logs),
        limit=limit,
        offset=offset,
    )


# ============================================================
# 10. W08 - QUẢN LÝ NGƯỜI DÙNG (FIREBASE AUTH)
# ============================================================


class UserListItemResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    uid: str
    email: str | None = None
    displayName: str | None = None
    disabled: bool
    emailVerified: bool
    createdAt: datetime | None = None
    lastSignInAt: datetime | None = None
    isAdmin: bool
    role: str = "user"
    status: str = "active"
    adminStatus: str | None = None


class UsersListResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[UserListItemResponse]


class UserStatusUpdateInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    disabled: bool


def _clean_profile_name(value: Any) -> str | None:
    if isinstance(value, str) and value.strip():
        return value.strip()
    return None


def _resolve_user_display_name(profile: dict[str, Any], auth_display_name: Any) -> str | None:
    # `displayName` is the canonical field written by the Android profile
    # repository; older/imported profiles may use fullName or name.
    for field_name in ("displayName", "fullName", "name"):
        candidate = _clean_profile_name(profile.get(field_name))
        if candidate:
            return candidate

    first_name = _clean_profile_name(profile.get("firstName"))
    last_name = _clean_profile_name(profile.get("lastName"))
    combined = " ".join(part for part in (first_name, last_name) if part)
    if combined:
        return combined

    return _clean_profile_name(auth_display_name)


def _user_record_to_response(user_record: Any, db: Any | None = None) -> UserListItemResponse:
    meta = getattr(user_record, "metadata", None)
    created_at = None
    last_sign_in_at = None
    if meta:
        created_raw = getattr(meta, "creation_timestamp", None) or getattr(meta, "creation_time", None)
        if created_raw is not None:
            created_at = _normalize_timestamp(created_raw)
        last_sign_in_raw = getattr(meta, "last_sign_in_timestamp", None) or getattr(meta, "last_sign_in_time", None)
        if last_sign_in_raw is not None:
            last_sign_in_at = _normalize_timestamp(last_sign_in_raw)

    db = db or get_firestore_client()
    profile_snapshot = db.collection("users").document(user_record.uid).get()
    profile_data = profile_snapshot.to_dict() if profile_snapshot.exists else {}
    if not isinstance(profile_data, dict):
        profile_data = {}

    roster = db.collection("adminMembers").document(user_record.uid).get()
    roster_data = roster.to_dict() if roster.exists else None
    role = roster_data.get("role") if roster_data and roster_data.get("role") in {"admin", "super_admin"} else "user"
    admin_status = roster_data.get("status") if role != "user" and roster_data.get("status") in {"active", "inactive"} else None
    is_admin = role in {"admin", "super_admin"} and admin_status == "active"

    return UserListItemResponse(
        uid=user_record.uid,
        email=user_record.email,
        displayName=_resolve_user_display_name(
            profile_data,
            getattr(user_record, "display_name", None),
        ),
        disabled=bool(user_record.disabled),
        emailVerified=bool(user_record.email_verified),
        createdAt=created_at,
        lastSignInAt=last_sign_in_at,
        isAdmin=is_admin,
        role=role,
        status="inactive" if bool(user_record.disabled) else "active",
        adminStatus=admin_status,
    )


@router.get(
    "/users",
    response_model=UsersListResponse,
)
def list_users(
    admin: AdminUser,
    response: Response,
    search: Annotated[
        str | None,
        Query(max_length=100),
    ] = None,
    disabled: Annotated[
        bool | None,
        Query(),
    ] = None,
):
    """W08: Lấy danh sách người dùng từ Firebase Authentication."""
    response.headers["Cache-Control"] = "no-store"

    try:
        db = get_firestore_client()
        page = firebase_auth.list_users()
        users = []
        for user_record in page.users:
            item = _user_record_to_response(user_record, db)
            if disabled is not None and item.disabled is not disabled:
                continue
            if search:
                needle = search.strip().casefold()
                haystack = " ".join(
                    [
                        item.uid,
                        item.email or "",
                        item.displayName or "",
                    ]
                ).casefold()
                if needle not in haystack:
                    continue
            users.append(item)

        users.sort(
            key=lambda u: u.createdAt or datetime.min.replace(tzinfo=timezone.utc),
            reverse=True,
        )
        return UsersListResponse(items=users)
    except Exception as error:
        logger.error("List users failed: %s", type(error).__name__)
        raise admin_unavailable() from None


@router.get(
    "/users/{uid}",
    response_model=UserListItemResponse,
)
def get_user_detail(
    uid: str,
    admin: AdminUser,
    response: Response,
):
    """W08: Lấy chi tiết người dùng theo UID từ Firebase Authentication."""
    response.headers["Cache-Control"] = "no-store"

    try:
        user_record = firebase_auth.get_user(uid)
        return _user_record_to_response(user_record, get_firestore_client())
    except firebase_auth.UserNotFoundError:
        raise admin_error(
            "user_not_found",
            "Không tìm thấy người dùng.",
            404,
        ) from None
    except Exception as error:
        logger.error("Get user detail failed: %s", type(error).__name__)
        raise admin_unavailable() from None


@router.patch(
    "/users/{uid}/status",
    response_model=UserListItemResponse,
)
def update_user_status(
    uid: str,
    payload: UserStatusUpdateInput,
    admin: AdminUser,
    response: Response,
):
    """W08: Cập nhật trạng thái Active/Inactive (disabled) của người dùng và ghi audit log."""
    response.headers["Cache-Control"] = "no-store"

    try:
        target_roster = get_firestore_client().collection("adminMembers").document(uid).get()
        target_data = target_roster.to_dict() if target_roster.exists else None
    except Exception:
        raise admin_unavailable() from None
    protected_super_admin = (
        uid == (get_settings().super_admin_uid or "").strip()
        or (target_data or {}).get("role") == "super_admin"
    )
    if payload.disabled and (admin.uid == uid or protected_super_admin):
        raise admin_error(
            "protected_admin_disable_forbidden",
            "Không thể vô hiệu hóa tài khoản Super Admin hoặc chính tài khoản quản trị đang đăng nhập.",
            400,
        )

    try:
        db = get_firestore_client()
        log_id = uuid4().hex
        now = now_utc()
        audit_data = {
            "actorUid": admin.uid,
            "action": "UPDATE_USER_STATUS",
            "resourceType": "users",
            "resourceId": uid,
            "createdAt": now,
            "description": f"Update user status · {uid}",
            "result": "pending",
            "auditStatus": "pending",
        }
        audit_ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(log_id)
        audit_ref.set(audit_data)

        try:
            user_record = firebase_auth.update_user(uid, disabled=payload.disabled)
        except Exception:
            try:
                audit_ref.update({"result": "failed", "auditStatus": "recorded"})
            except Exception as audit_error:
                logger.error("User status failure audit update failed: %s", type(audit_error).__name__)
            raise

        try:
            audit_ref.update({"result": "success", "auditStatus": "recorded"})
        except Exception as audit_error:
            logger.error("User status success audit update failed: %s", type(audit_error).__name__)
            raise admin_error(
                "audit_completion_pending",
                "User status was updated, but its audit result is still pending.",
                503,
            ) from None

        return _user_record_to_response(user_record, db)
    except firebase_auth.UserNotFoundError:
        raise admin_error(
            "user_not_found",
            "Không tìm thấy người dùng.",
            404,
        ) from None
    except HTTPException:
        raise
    except Exception as error:
        logger.error("Update user status failed: %s", type(error).__name__)
        raise admin_unavailable() from None

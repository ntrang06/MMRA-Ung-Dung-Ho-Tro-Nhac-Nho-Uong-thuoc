
import logging
from datetime import date, datetime, timedelta, timezone
from typing import Annotated

from fastapi import (
    APIRouter,
    HTTPException,
    Path,
    Query,
    Response,
)
from firebase_admin import messaging
from google.api_core.exceptions import GoogleAPICallError
from google.cloud.firestore_v1.base_query import FieldFilter
from pydantic import BaseModel, ConfigDict, Field

from app.api.deps import (
    AuthenticatedUser,
    CurrentUser,
)
from app.api.v1.endpoints import family
from app.core.firebase import get_firebase_app
from app.repositories import schedule_repository
from app.repositories.medication_repository import (
    MedicationRepository,
)
from app.schemas.medication import (
    DoseStatus,
    ScheduleResponse,
)


logger = logging.getLogger(__name__)

router = APIRouter(
    prefix="/family",
    tags=["Family"],
)

LinkId = Annotated[
    str,
    Path(pattern=r"^[0-9a-f]{64}$"),
]


# ============================================================
# 1. RESPONSE SCHEMAS
# ============================================================

class SharedSchedulesResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[ScheduleResponse]


class SharedDose(BaseModel):
    model_config = ConfigDict(extra="forbid")

    doseId: str
    localDate: date
    scheduledAt: datetime
    status: DoseStatus
    actionAt: datetime | None = None
    nextReminderAt: datetime | None = None

    medicineName: str | None = None
    strength: str | None = None
    strengthUnit: str | None = None
    dosageForm: str | None = None
    doseQuantity: str | None = None
    doseUnit: str | None = None
    mealInstruction: str | None = None


class SharedDosesResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[SharedDose]


class FamilyAlert(BaseModel):
    model_config = ConfigDict(extra="forbid")

    alertId: str
    linkId: str
    ownerUid: str
    doseId: str
    localDate: date
    scheduledAt: datetime
    status: DoseStatus
    actionAt: datetime | None = None


class FamilyAlertsResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    items: list[FamilyAlert]


class CaregiverReminderRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    doseId: Annotated[
        str | None,
        Field(default=None, pattern=r"^[0-9a-f]{64}$"),
    ] = None
    localDate: date | None = None


class CaregiverReminderResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    linkId: str
    doseId: str
    status: str
    sentCount: int
    title: str
    body: str


# ============================================================
# 2. HELPERS
# ============================================================

def shared_data_error(
    code: str,
    message: str,
    status_code: int,
) -> HTTPException:
    return HTTPException(
        status_code=status_code,
        detail={
            "code": code,
            "message": message,
        },
    )


def get_shared_owner(
    link_id: str,
    current_user: CurrentUser,
    permission: str,
) -> CurrentUser:
    """
    Kiểm tra quan hệ Family và quyền chia sẻ.

    Trả về chủ sở hữu dữ liệu, không sử dụng UID
    do người chăm sóc tự nhập trong request.
    """
    db = family.get_firestore_client()

    reference = (
        db.collection("familyLinks")
        .document(link_id)
    )

    snapshot = reference.get()

    if not snapshot.exists:
        raise shared_data_error(
            "family_not_found",
            "Không tìm thấy liên kết Family.",
            404,
        )

    data = snapshot.to_dict() or {}

    if data.get("status") != "active":
        raise shared_data_error(
            "family_not_found",
            "Không tìm thấy liên kết Family.",
            404,
        )

    owner_uid = data.get("ownerUid")
    caregiver_uid = data.get("caregiverUid")

    if (
        not isinstance(owner_uid, str)
        or not owner_uid
        or "/" in owner_uid
        or not isinstance(caregiver_uid, str)
        or not caregiver_uid
        or "/" in caregiver_uid
        or owner_uid == caregiver_uid
    ):
        raise shared_data_error(
            "family_not_found",
            "Liên kết Family không hợp lệ.",
            404,
        )

    if current_user.uid not in {
        owner_uid,
        caregiver_uid,
    }:
        # Không tiết lộ liên kết có tồn tại hay không.
        raise shared_data_error(
            "family_not_found",
            "Không tìm thấy liên kết Family.",
            404,
        )

    if current_user.uid == caregiver_uid:
        permissions = data.get("permissions") or {}

        if (
            not isinstance(permissions, dict)
            or permissions.get(permission) is not True
        ):
            raise shared_data_error(
                "permission_denied",
                "Chưa được cấp quyền xem thông tin này.",
                403,
            )

    return CurrentUser(uid=owner_uid)


def ensure_permission_still_active(
    link_id: str,
    current_user: CurrentUser,
    permission: str,
) -> None:
    """
    Kiểm tra lại sau khi đọc dữ liệu, nhằm hạn chế
    trả dữ liệu khi quyền vừa bị thu hồi.
    """
    get_shared_owner(
        link_id,
        current_user,
        permission,
    )


def family_read_unavailable() -> HTTPException:
    logger.exception(
        "Cannot read shared Family information."
    )

    return shared_data_error(
        "family_data_unavailable",
        "Chưa tải được dữ liệu người thân. "
        "Vui lòng thử lại.",
        503,
    )


def _extract_missed_alerts(
    link_id: str,
    owner_uid: str,
    saved_doses: list[dict],
) -> list[FamilyAlert]:
    """Chỉ tạo cảnh báo cho các liều đã được xác nhận trạng thái MISSED."""
    alerts: list[FamilyAlert] = []

    for dose in saved_doses:
        if dose.get("status") != DoseStatus.MISSED:
            continue

        dose_id = str(dose.get("doseId") or "")
        if not dose_id:
            continue

        alerts.append(
            FamilyAlert.model_validate({
                "alertId": f"{link_id}:{dose_id}",
                "linkId": link_id,
                "ownerUid": owner_uid,
                "doseId": dose_id,
                "localDate": dose.get("localDate"),
                "scheduledAt": dose.get("scheduledAt"),
                "status": dose.get("status"),
                "actionAt": dose.get("actionAt"),
            })
        )

    return alerts


# ============================================================
# 3. GET - LỊCH UỐNG CỦA NGƯỜI THÂN
# ============================================================

@router.get(
    "/members/{link_id}/schedules",
    response_model=SharedSchedulesResponse,
)
def get_shared_schedules(
    link_id: LinkId,
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    try:
        owner = get_shared_owner(
            link_id,
            user,
            "viewSchedule",
        )

        # Chỉ đọc lịch; không tạo hay sửa dữ liệu.
        schedules = schedule_repository.list_schedules(
            owner
        )

        ensure_permission_still_active(
            link_id,
            user,
            "viewSchedule",
        )

        return SharedSchedulesResponse(
            items=schedules
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise family_read_unavailable() from None


# ============================================================
# 4. GET - TRẠNG THÁI LIỀU NGƯỜI THÂN
# ============================================================

@router.get(
    "/members/{link_id}/doses",
    response_model=SharedDosesResponse,
    response_model_exclude_none=True,
)
def get_shared_doses(
    link_id: LinkId,
    user: AuthenticatedUser,
    response: Response,
    target_date: Annotated[
        date,
        Query(alias="date"),
    ],
):
    response.headers["Cache-Control"] = "no-store"

    try:
        owner = get_shared_owner(
            link_id,
            user,
            "viewDoseStatus",
        )

        db = family.get_firestore_client()

        link_ref = (
            db.collection("familyLinks")
            .document(link_id)
        )

        link_data = link_ref.get().to_dict() or {}

        share_details = (
            link_data.get("shareMedicineDetails") is True
        )

        saved_doses = MedicationRepository.list_doses(
            owner,
            target_date,
        )

        items = []

        for dose in saved_doses:
            item = {
                "doseId": dose.get("doseId"),
                "localDate": dose.get("localDate"),
                "scheduledAt": dose.get("scheduledAt"),
                "status": dose.get("status"),
                "actionAt": dose.get("actionAt"),
                "nextReminderAt": dose.get(
                    "nextReminderAt"
                ),
            }

            if share_details:
                medicine = dose.get("medicineSnapshot") or {}

                item.update({
                    "medicineName": medicine.get("medicineName"),
                    "strength": medicine.get("strength"),
                    "strengthUnit": medicine.get("strengthUnit"),
                    "dosageForm": medicine.get("dosageForm"),
                    "doseQuantity": dose.get("doseQuantity"),
                    "doseUnit": dose.get("doseUnit"),
                    "mealInstruction": dose.get("mealInstruction"),
                })

            items.append(
                SharedDose.model_validate(item)
            )

        ensure_permission_still_active(
            link_id,
            user,
            "viewDoseStatus",
        )

        latest_link = link_ref.get().to_dict() or {}

        if (
            share_details
            and latest_link.get("shareMedicineDetails") is not True
        ):
            raise shared_data_error(
                "permission_denied",
                "Quyen chia se thong tin thuoc da thay doi.",
                403,
            )

        ensure_permission_still_active(
            link_id,
            user,
            "viewDoseStatus",
        )

        return SharedDosesResponse(
            items=items
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise family_read_unavailable() from None


# ============================================================
# 5. GET - CẢNH BÁO CHO NGƯỜI CHĂM SÓC
# ============================================================


@router.get(
    "/alerts",
    response_model=FamilyAlertsResponse,
)
def get_family_alerts(
    user: AuthenticatedUser,
    response: Response,
    target_date: Annotated[
        date | None,
        Query(alias="date"),
    ] = None,
    link_id: Annotated[
        str | None,
        Query(
            alias="linkId",
            pattern=r"^[0-9a-f]{64}$",
        ),
    ] = None,
):
    response.headers["Cache-Control"] = "no-store"
    resolved_date = (
        target_date or datetime.now(timezone.utc).date()
    )

    try:
        alerts: list[FamilyAlert] = []

        if link_id is not None:
            owner = get_shared_owner(
                link_id,
                user,
                "receiveMissedDoseAlerts",
            )
            saved_doses = MedicationRepository.list_doses(
                owner,
                resolved_date,
            )
            ensure_permission_still_active(
                link_id,
                user,
                "receiveMissedDoseAlerts",
            )
            alerts = _extract_missed_alerts(
                link_id,
                owner.uid,
                saved_doses,
            )
        else:
            db = family.get_firestore_client()
            snapshots = (
                db.collection("familyLinks")
                .where(
                    filter=FieldFilter(
                        "caregiverUid",
                        "==",
                        user.uid,
                    )
                )
                .stream()
            )
            seen_links: set[str] = set()

            for snapshot in snapshots:
                if not getattr(snapshot, "exists", True):
                    continue

                current_link_id = snapshot.id
                if current_link_id in seen_links:
                    continue

                data = snapshot.to_dict() or {}
                if data.get("status") != "active":
                    continue

                owner_uid = data.get("ownerUid")
                caregiver_uid = data.get("caregiverUid")

                if (
                    caregiver_uid != user.uid
                    or not isinstance(owner_uid, str)
                    or not owner_uid
                    or "/" in owner_uid
                    or owner_uid == caregiver_uid
                ):
                    continue

                permissions = data.get("permissions") or {}
                if (
                    not isinstance(permissions, dict)
                    or permissions.get(
                        "receiveMissedDoseAlerts"
                    )
                    is not True
                ):
                    continue

                seen_links.add(current_link_id)

                saved_doses = (
                    MedicationRepository.list_doses(
                        CurrentUser(uid=owner_uid),
                        resolved_date,
                    )
                )

                ensure_permission_still_active(
                    current_link_id,
                    user,
                    "receiveMissedDoseAlerts",
                )

                alerts.extend(
                    _extract_missed_alerts(
                        current_link_id,
                        owner_uid,
                        saved_doses,
                    )
                )

        alerts.sort(
            key=lambda item: (
                item.scheduledAt,
                item.linkId,
                item.doseId,
            )
        )

        return FamilyAlertsResponse(items=alerts)

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise family_read_unavailable() from None


# ============================================================
# 6. POST - GỬI LỜI NHẮC FCM CHO NGƯỜI THÂN
# ============================================================

_VN_TZ = timezone(timedelta(hours=7))


def _format_dose_medicine_label(dose: dict) -> str:
    snapshot = dose.get("medicineSnapshot") or {}
    if not isinstance(snapshot, dict):
        return "uống thuốc"

    name = str(snapshot.get("medicineName") or "").strip()
    if not name:
        return "uống thuốc"

    strength = str(snapshot.get("strength") or "").strip()
    strength_unit = str(snapshot.get("strengthUnit") or "").strip()

    if strength and strength_unit:
        if strength.lower().endswith(strength_unit.lower()):
            return f"{name} {strength}"
        return f"{name} {strength} {strength_unit}"
    if strength:
        return f"{name} {strength}"
    return name


def _format_dose_time_str(dose: dict) -> str:
    minute = dose.get("minuteOfDay")
    if isinstance(minute, int) and not isinstance(minute, bool) and 0 <= minute < 1440:
        return f"{minute // 60:02d}:{minute % 60:02d}"

    scheduled_at = dose.get("scheduledAt")
    if isinstance(scheduled_at, str):
        try:
            scheduled_at = datetime.fromisoformat(scheduled_at.replace("Z", "+00:00"))
        except ValueError:
            scheduled_at = None

    if isinstance(scheduled_at, datetime):
        if scheduled_at.tzinfo is None:
            scheduled_at = scheduled_at.replace(tzinfo=timezone.utc)
        return scheduled_at.astimezone(_VN_TZ).strftime("%H:%M")

    return "đến giờ"


def _list_owner_fcm_tokens(owner_uid: str) -> list[str]:
    db = family.get_firestore_client()
    snapshots = (
        db.collection("users")
        .document(owner_uid)
        .collection("devices")
        .stream()
    )

    preferred: list[str] = []
    fallback: list[str] = []
    seen_preferred: set[str] = set()
    seen_fallback: set[str] = set()

    for snapshot in snapshots:
        if not getattr(snapshot, "exists", True):
            continue
        data = snapshot.to_dict() or {}
        token = str(data.get("fcmToken") or "").strip()
        if not token:
            continue

        if data.get("notificationsEnabled") is False:
            if token not in seen_fallback:
                seen_fallback.add(token)
                fallback.append(token)
        else:
            if token not in seen_preferred:
                seen_preferred.add(token)
                preferred.append(token)

    return preferred or fallback


def send_fcm_notification(
    token: str,
    title: str,
    body: str,
    data: dict[str, str],
) -> str:
    message = messaging.Message(
        token=token,
        notification=messaging.Notification(
            title=title,
            body=body,
        ),
        data=data,
    )
    return messaging.send(message, app=get_firebase_app())


def _select_remindable_dose(
    owner: CurrentUser,
    payload: CaregiverReminderRequest,
) -> dict:
    if payload.doseId is not None:
        dose = MedicationRepository.get_dose(owner, payload.doseId)
        if dose is None:
            raise shared_data_error(
                "dose_not_found",
                "Không tìm thấy liều uống cần nhắc.",
                404,
            )
        return dose

    target_date = payload.localDate or datetime.now(_VN_TZ).date()
    saved_doses = MedicationRepository.list_doses(owner, target_date)
    if not saved_doses:
        raise shared_data_error(
            "no_dose_to_remind",
            "Người thân chưa có liều uống nào trong ngày cần nhắc.",
            404,
        )

    missed = [
        dose
        for dose in saved_doses
        if str(dose.get("status") or "").upper() == DoseStatus.MISSED.value
    ]
    if missed:
        return missed[0]

    pending = [
        dose
        for dose in saved_doses
        if str(dose.get("status") or "").upper() == DoseStatus.PENDING.value
    ]
    if pending:
        return pending[0]

    if any(
        str(dose.get("status") or "").upper() == DoseStatus.TAKEN.value
        for dose in saved_doses
    ):
        raise shared_data_error(
            "dose_already_taken",
            "Người thân đã uống thuốc, không cần gửi lời nhắc.",
            409,
        )

    raise shared_data_error(
        "no_unconfirmed_dose",
        "Không có liều uống nào chưa xác nhận hoặc bị trễ để gửi lời nhắc.",
        409,
    )


@router.post(
    "/members/{link_id}/remind",
    response_model=CaregiverReminderResponse,
)
def send_caregiver_reminder(
    link_id: LinkId,
    payload: CaregiverReminderRequest,
    user: AuthenticatedUser,
    response: Response,
):
    response.headers["Cache-Control"] = "no-store"

    try:
        owner = get_shared_owner(
            link_id,
            user,
            "viewDoseStatus",
        )

        if user.uid == owner.uid:
            raise shared_data_error(
                "permission_denied",
                "Chỉ người chăm sóc mới có thể gửi lời nhắc.",
                403,
            )

        dose = _select_remindable_dose(owner, payload)
        dose_status = str(dose.get("status") or "").upper()

        if dose_status == DoseStatus.TAKEN.value:
            raise shared_data_error(
                "dose_already_taken",
                "Liều thuốc này đã được xác nhận đã uống, không gửi lời nhắc.",
                409,
            )

        if dose_status not in {
            DoseStatus.PENDING.value,
            DoseStatus.MISSED.value,
        }:
            raise shared_data_error(
                "dose_not_remindable",
                "Chỉ có thể gửi lời nhắc cho liều chưa xác nhận hoặc bị trễ.",
                409,
            )

        ensure_permission_still_active(
            link_id,
            user,
            "viewDoseStatus",
        )

        dose_id = str(dose.get("doseId") or "")
        title = "Lời nhắc từ người thân"
        med_label = _format_dose_medicine_label(dose)
        time_str = _format_dose_time_str(dose)
        body = (
            f"Người chăm sóc vừa gửi lời nhắc: Bạn có liều {med_label} "
            f"lúc {time_str} chưa được xác nhận. Hãy kiểm tra tình trạng uống thuốc nhé."
        )

        tokens = _list_owner_fcm_tokens(owner.uid)
        if not tokens:
            raise shared_data_error(
                "owner_device_not_found",
                "Chưa tìm thấy thiết bị nhận thông báo của người thân.",
                404,
            )

        fcm_data = {
            "type": "caregiver_reminder",
            "linkId": link_id,
            "doseId": dose_id,
            "title": title,
            "body": body,
        }

        sent_count = 0
        for token in tokens:
            try:
                send_fcm_notification(
                    token=token,
                    title=title,
                    body=body,
                    data=fcm_data,
                )
                sent_count += 1
            except Exception:
                logger.warning(
                    "Failed sending caregiver FCM reminder to an owner device."
                )

        if sent_count == 0:
            raise shared_data_error(
                "fcm_send_failed",
                "Không thể gửi thông báo đẩy lúc này. Vui lòng thử lại.",
                503,
            )

        return CaregiverReminderResponse(
            linkId=link_id,
            doseId=dose_id,
            status="sent",
            sentCount=sent_count,
            title=title,
            body=body,
        )

    except HTTPException:
        raise

    except GoogleAPICallError:
        raise family_read_unavailable() from None


from datetime import date, datetime, timezone
from unittest.mock import Mock

import pytest
from fastapi import HTTPException, Response
from fastapi.routing import APIRoute, iter_route_contexts
from fastapi.testclient import TestClient

from app.api.deps import CurrentUser
from app.api.v1.endpoints import family_shared
from app.main import app


LINK_ID = "a" * 64

# AB: người được chăm sóc, sở hữu lịch uống thuốc.
OWNER_UID = "owner-001"

# VS: người chăm sóc, tạo lời mời.
CAREGIVER_UID = "caregiver-001"

TODAY = date(2026, 11, 27)
NOW = datetime(
    2026, 11, 27, 8, 0,
    tzinfo=timezone.utc,
)


def mock_family_link(
    monkeypatch,
    *,
    status="active",
    permissions=None,
):
    if permissions is None:
        permissions = {
            "viewSchedule": False,
            "viewDoseStatus": False,
            "receiveMissedDoseAlerts": False,
        }

    snapshot = Mock()
    snapshot.exists = True
    snapshot.to_dict.return_value = {
        "ownerUid": OWNER_UID,
        "caregiverUid": CAREGIVER_UID,
        "status": status,
        "permissions": permissions,
    }

    reference = Mock()
    reference.get.return_value = snapshot

    db = Mock()
    db.collection.return_value.document.return_value = reference

    monkeypatch.setattr(
        family_shared.family,
        "get_firestore_client",
        lambda: db,
    )

    return reference


def test_stranger_cannot_read_family_data(monkeypatch):
    mock_family_link(
        monkeypatch,
        permissions={"viewSchedule": True},
    )

    with pytest.raises(HTTPException) as exc:
        family_shared.get_shared_owner(
            LINK_ID,
            CurrentUser(uid="stranger-001"),
            "viewSchedule",
        )

    assert exc.value.status_code == 404


def test_revoked_family_link_cannot_be_read(monkeypatch):
    mock_family_link(
        monkeypatch,
        status="revoked",
        permissions={"viewDoseStatus": True},
    )

    with pytest.raises(HTTPException) as exc:
        family_shared.get_shared_owner(
            LINK_ID,
            CurrentUser(uid=CAREGIVER_UID),
            "viewDoseStatus",
        )

    assert exc.value.status_code == 404


def test_caregiver_without_permission_gets_403(monkeypatch):
    # Kiểm tra các liên kết cũ hoặc đã bị thu hồi quyền.
    mock_family_link(monkeypatch)

    with pytest.raises(HTTPException) as exc:
        family_shared.get_shared_owner(
            LINK_ID,
            CurrentUser(uid=CAREGIVER_UID),
            "viewDoseStatus",
        )

    assert exc.value.status_code == 403


def test_caregiver_with_permission_can_read(monkeypatch):
    mock_family_link(
        monkeypatch,
        permissions={
            "viewSchedule": True,
            "viewDoseStatus": True,
        },
    )

    owner = family_shared.get_shared_owner(
        LINK_ID,
        CurrentUser(uid=CAREGIVER_UID),
        "viewSchedule",
    )

    assert owner.uid == OWNER_UID


def test_owner_can_read_own_link(monkeypatch):
    mock_family_link(monkeypatch)

    owner = family_shared.get_shared_owner(
        LINK_ID,
        CurrentUser(uid=OWNER_UID),
        "viewSchedule",
    )

    assert owner.uid == OWNER_UID


def test_shared_dose_has_no_medicine_details():
    dose = family_shared.SharedDose(
        doseId="b" * 64,
        localDate=TODAY,
        scheduledAt=NOW,
        status="TAKEN",
        actionAt=NOW,
    )

    data = dose.model_dump(exclude_none=True)

    assert data["status"] == "TAKEN"

    private_fields = (
        "medicineName",
        "medicineSnapshot",
        "medicineId",
        "strength",
        "strengthUnit",
        "dosageForm",
        "doseQuantity",
        "doseUnit",
        "mealInstruction",
    )

    for field in private_fields:
        assert field not in data


def test_shared_doses_reads_owner_records(monkeypatch):
    mock_family_link(
        monkeypatch,
        permissions={
            "viewDoseStatus": True,
        },
    )

    called = []

    def fake_list_doses(user, target_date):
        called.append((user.uid, target_date))

        return [{
            "doseId": "b" * 64,
            "localDate": TODAY.isoformat(),
            "scheduledAt": NOW,
            "status": "TAKEN",
            "actionAt": NOW,
            "nextReminderAt": None,
            "medicineSnapshot": {
                "medicineName": "Private medicine",
            },
        }]

    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "list_doses",
        fake_list_doses,
    )

    result = family_shared.get_shared_doses(
        link_id=LINK_ID,
        user=CurrentUser(uid=CAREGIVER_UID),
        response=Response(),
        target_date=TODAY,
    )

    assert called == [(OWNER_UID, TODAY)]
    assert len(result.items) == 1
    assert result.items[0].status == "TAKEN"

    data = result.items[0].model_dump()
    assert "medicineSnapshot" not in data


def test_reading_doses_does_not_generate_new_doses(
    monkeypatch,
):
    mock_family_link(
        monkeypatch,
        permissions={
            "viewDoseStatus": True,
        },
    )

    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "list_doses",
        lambda user, target_date: [],
    )

    result = family_shared.get_shared_doses(
        link_id=LINK_ID,
        user=CurrentUser(uid=CAREGIVER_UID),
        response=Response(),
        target_date=TODAY,
    )

    assert result.items == []


def test_permission_revoked_during_read_is_rejected(
    monkeypatch,
):
    reference = mock_family_link(
        monkeypatch,
        permissions={
            "viewDoseStatus": True,
        },
    )

    active_snapshot = reference.get.return_value

    revoked_snapshot = Mock()
    revoked_snapshot.exists = True
    revoked_snapshot.to_dict.return_value = {
        "ownerUid": OWNER_UID,
        "caregiverUid": CAREGIVER_UID,
        "status": "revoked",
        "permissions": {},
        "shareMedicineDetails": False,
    }

    reference.get.return_value = active_snapshot

    def fake_list_doses(user, target_date):
        assert user.uid == OWNER_UID
        assert target_date == TODAY

        reference.get.return_value = revoked_snapshot

        return []

    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "list_doses",
        fake_list_doses,
    )

    with pytest.raises(HTTPException) as exc:
        family_shared.get_shared_doses(
            link_id=LINK_ID,
            user=CurrentUser(uid=CAREGIVER_UID),
            response=Response(),
            target_date=TODAY,
        )

    assert exc.value.status_code == 404


def test_family_shared_routes_registered():
    operations = {
        (method, context.path)
        for context in iter_route_contexts(app.routes)
        if isinstance(context.route, APIRoute)
        for method in context.methods
    }

    assert (
        "GET",
        "/api/v1/family/members/{link_id}/schedules",
    ) in operations

    assert (
        "GET",
        "/api/v1/family/members/{link_id}/doses",
    ) in operations

    assert (
        "GET",
        "/api/v1/family/alerts",
    ) in operations

    assert (
        "POST",
        "/api/v1/family/members/{link_id}/remind",
    ) in operations


def test_family_shared_requires_login():
    with TestClient(app) as client:
        response = client.get(
            f"/api/v1/family/members/{LINK_ID}/doses",
            params={"date": TODAY.isoformat()},
        )

        alerts_response = client.get(
            "/api/v1/family/alerts"
        )

    assert response.status_code == 401
    assert alerts_response.status_code == 401


def _make_dose(
    dose_id: str,
    status: str,
    scheduled_at: datetime,
):
    return {
        "doseId": dose_id,
        "localDate": TODAY.isoformat(),
        "scheduledAt": scheduled_at,
        "status": status,
        "actionAt": (
            scheduled_at if status == "MISSED" else None
        ),
        "nextReminderAt": None,
        "medicineSnapshot": {
            "medicineName": "Metformin Private",
        },
    }


def test_family_alerts_returns_only_confirmed_missed_doses(
    monkeypatch,
):
    link_allowed = "a" * 64
    link_blocked = "b" * 64
    link_revoked = "c" * 64

    links_store = {
        link_allowed: {
            "ownerUid": OWNER_UID,
            "caregiverUid": CAREGIVER_UID,
            "status": "active",
            "permissions": {
                "viewSchedule": False,
                "viewDoseStatus": False,
                "receiveMissedDoseAlerts": True,
            },
        },
        link_blocked: {
            "ownerUid": "owner-002",
            "caregiverUid": CAREGIVER_UID,
            "status": "active",
            "permissions": {
                "viewSchedule": True,
                "viewDoseStatus": True,
                "receiveMissedDoseAlerts": False,
            },
        },
        link_revoked: {
            "ownerUid": "owner-003",
            "caregiverUid": CAREGIVER_UID,
            "status": "revoked",
            "permissions": {
                "receiveMissedDoseAlerts": True,
            },
        },
    }

    def make_snap(doc_id, data):
        snap = Mock()
        snap.exists = data is not None
        snap.id = doc_id
        snap.to_dict.return_value = data
        return snap

    query = Mock()
    query.stream.return_value = iter(
        [
            make_snap(k, v)
            for k, v in links_store.items()
        ]
    )

    collection = Mock()
    collection.where.return_value = query
    collection.document.side_effect = (
        lambda doc_id: Mock(
            get=lambda: make_snap(
                doc_id,
                links_store.get(doc_id),
            )
        )
    )

    db = Mock()
    db.collection.return_value = collection

    monkeypatch.setattr(
        family_shared.family,
        "get_firestore_client",
        lambda: db,
    )

    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "list_doses",
        lambda user, target_date: (
            [
                _make_dose("d" * 64, "PENDING", NOW),
                _make_dose("e" * 64, "TAKEN", NOW),
                _make_dose("f" * 64, "MISSED", NOW),
                _make_dose("0" * 64, "SKIPPED", NOW),
                _make_dose("1" * 64, "CANCELLED", NOW),
            ]
            if user.uid == OWNER_UID
            else [
                _make_dose("2" * 64, "MISSED", NOW)
            ]
        ),
    )

    response = Response()

    result = family_shared.get_family_alerts(
        user=CurrentUser(uid=CAREGIVER_UID),
        response=response,
        target_date=TODAY,
        link_id=None,
    )

    assert response.headers["cache-control"] == "no-store"
    assert len(result.items) == 1

    alert = result.items[0]

    assert alert.linkId == link_allowed
    assert alert.ownerUid == OWNER_UID
    assert alert.doseId == "f" * 64
    assert alert.status == "MISSED"

    dumped = alert.model_dump()

    assert "medicineName" not in dumped
    assert "medicineSnapshot" not in dumped


def test_family_alerts_with_link_id_checks_permission_and_revocation(
    monkeypatch,
):
    mock_family_link(
        monkeypatch,
        permissions={
            "viewSchedule": True,
            "viewDoseStatus": True,
            "receiveMissedDoseAlerts": False,
        },
    )

    with pytest.raises(HTTPException) as exc:
        family_shared.get_family_alerts(
            user=CurrentUser(uid=CAREGIVER_UID),
            response=Response(),
            target_date=TODAY,
            link_id=LINK_ID,
        )

    assert exc.value.status_code == 403

    reference = mock_family_link(
        monkeypatch,
        permissions={
            "receiveMissedDoseAlerts": True,
        },
    )

    revoked_snapshot = Mock()
    revoked_snapshot.exists = True
    revoked_snapshot.to_dict.return_value = {
        "ownerUid": OWNER_UID,
        "caregiverUid": CAREGIVER_UID,
        "status": "revoked",
        "permissions": {},
    }

    reference.get.side_effect = [
        reference.get.return_value,
        revoked_snapshot,
    ]

    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "list_doses",
        lambda user, target_date: [
            _make_dose("f" * 64, "MISSED", NOW)
        ],
    )

    with pytest.raises(HTTPException) as exc:
        family_shared.get_family_alerts(
            user=CurrentUser(uid=CAREGIVER_UID),
            response=Response(),
            target_date=TODAY,
            link_id=LINK_ID,
        )

    assert exc.value.status_code == 404


# ============================================================
# KIỂM THỬ LUỒNG FAMILY MỚI
#
# VS: caregiver, tạo mã.
# AB: owner, nhận mã và đồng ý chia sẻ.
#
# Sau kết nối:
# - VS xem dữ liệu thuốc của AB.
# - Người lạ không truy cập được.
# - AB có thể thu hồi quyền.
# - Hủy liên kết chặn toàn bộ quyền truy cập.
# ============================================================

def test_two_account_family_lifecycle_grant_toggle_and_revoke(
    monkeypatch,
):
    from app.api import deps
    from app.api.v1.endpoints import family

    store: dict[str, dict[str, dict]] = {
        "familyInvitations": {},
        "familyLinks": {},
    }

    class Snap:
        def __init__(
            self,
            doc_id: str,
            data: dict | None,
        ):
            self.id = doc_id
            self._data = (
                dict(data)
                if data is not None
                else None
            )

        @property
        def exists(self) -> bool:
            return self._data is not None

        def to_dict(self):
            return (
                dict(self._data)
                if self._data is not None
                else None
            )

    class DocRef:
        def __init__(
            self,
            col_name: str,
            doc_id: str,
        ):
            self.col_name = col_name
            self.id = doc_id

        def get(self, transaction=None):
            return Snap(
                self.id,
                store[self.col_name].get(self.id),
            )

        def create(self, data: dict):
            store[self.col_name][self.id] = dict(data)

    class Tx:
        def create(self, ref, data):
            ref.create(data)

        def set(self, ref, data):
            store[ref.col_name][ref.id] = dict(data)

        def update(self, ref, updates):
            store[ref.col_name][ref.id].update(updates)

    class Query:
        def __init__(
            self,
            col_name: str,
            filters=None,
        ):
            self.col_name = col_name
            self.filters = list(filters or [])

        def where(self, *, filter):
            return Query(
                self.col_name,
                self.filters + [filter],
            )

        def stream(self):
            result = []

            for doc_id, data in store[
                self.col_name
            ].items():
                matches = all(
                    flt.op_string == "=="
                    and data.get(flt.field_path)
                    == flt.value
                    for flt in self.filters
                )

                if matches:
                    result.append(
                        Snap(doc_id, data)
                    )

            return iter(result)

    class DB:
        def collection(self, col_name: str):
            return type(
                "Col",
                (),
                {
                    "document": (
                        lambda _s, doc_id:
                        DocRef(col_name, doc_id)
                    ),
                    "where": (
                        lambda _s, *, filter:
                        Query(col_name, [filter])
                    ),
                },
            )()

        def transaction(self):
            return Tx()

    db = DB()

    monkeypatch.setattr(
        family,
        "get_firestore_client",
        lambda: db,
    )

    monkeypatch.setattr(
        family.google_firestore,
        "transactional",
        lambda fn: fn,
    )

    monkeypatch.setattr(
        family_shared.schedule_repository,
        "list_schedules",
        lambda user: [],
    )

    # Liều thuốc thuộc tài khoản AB.
    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "list_doses",
        lambda user, target_date: (
            [
                _make_dose(
                    "a" * 64,
                    "PENDING",
                    NOW,
                ),
                _make_dose(
                    "b" * 64,
                    "MISSED",
                    NOW,
                ),
            ]
            if user.uid == OWNER_UID
            else []
        ),
    )

    tokens = {
        "tok-owner": {
            "uid": OWNER_UID,
        },
        "tok-caregiver": {
            "uid": CAREGIVER_UID,
        },
        "tok-stranger": {
            "uid": "stranger-001",
        },
    }

    monkeypatch.setattr(
        deps,
        "get_firebase_app",
        lambda: object(),
    )

    monkeypatch.setattr(
        deps.auth,
        "verify_id_token",
        lambda token, app=None, check_revoked=False:
            tokens[token],
    )

    owner_headers = {
        "Authorization": "Bearer tok-owner",
    }

    caregiver_headers = {
        "Authorization": "Bearer tok-caregiver",
    }

    stranger_headers = {
        "Authorization": "Bearer tok-stranger",
    }

    date_param = TODAY.isoformat()

    with TestClient(app) as client:

        # ==============================================
        # 1. VS TẠO LỜI MỜI
        # ==============================================

        invitation = client.post(
            "/api/v1/family/invitations",
            headers=caregiver_headers,
        )

        assert invitation.status_code == 201

        invitation_code = invitation.json()["code"]
        invitation_id = invitation.json()["invitationId"]

        stored_invitation = store[
            "familyInvitations"
        ][invitation_id]

        assert (
            stored_invitation["inviterUid"]
            == CAREGIVER_UID
        )

        assert (
            stored_invitation["inviterRole"]
            == "caregiver"
        )

        # ==============================================
        # 2. AB NHẬN LỜI MỜI
        # ==============================================

        accepted = client.post(
            "/api/v1/family/invitations/accept",
            headers=owner_headers,
            json={
                "code": invitation_code,
            },
        )

        assert accepted.status_code == 200

        link_id = accepted.json()["linkId"]

        assert accepted.json()["status"] == "active"

        # ==============================================
        # 3. KIỂM TRA CHIỀU VAI TRÒ
        # ==============================================

        saved_link = store["familyLinks"][link_id]

        assert saved_link["ownerUid"] == OWNER_UID
        assert saved_link["caregiverUid"] == CAREGIVER_UID
        assert saved_link["status"] == "active"

        # AB đã đồng ý chia sẻ khi kết nối.
        assert saved_link["permissions"] == {
            "viewSchedule": True,
            "viewDoseStatus": True,
            "receiveMissedDoseAlerts": True,
        }

        # ==============================================
        # 4. KIỂM TRA DANH SÁCH FAMILY
        # ==============================================

        caregiver_members = client.get(
            "/api/v1/family/members",
            headers=caregiver_headers,
        )

        assert caregiver_members.status_code == 200

        caregiver_items = caregiver_members.json()["items"]

        assert len(caregiver_items) == 1
        assert caregiver_items[0]["role"] == "caregiver"
        assert caregiver_items[0]["memberUid"] == OWNER_UID

        owner_members = client.get(
            "/api/v1/family/members",
            headers=owner_headers,
        )

        assert owner_members.status_code == 200

        owner_items = owner_members.json()["items"]

        assert len(owner_items) == 1
        assert owner_items[0]["role"] == "owner"
        assert owner_items[0]["memberUid"] == CAREGIVER_UID

        # ==============================================
        # 5. VS XEM LỊCH VÀ LIỀU CỦA AB
        # ==============================================

        schedule_response = client.get(
            f"/api/v1/family/members/{link_id}/schedules",
            headers=caregiver_headers,
        )

        assert schedule_response.status_code == 200

        dose_response = client.get(
            f"/api/v1/family/members/{link_id}/doses",
            headers=caregiver_headers,
            params={"date": date_param},
        )

        assert dose_response.status_code == 200

        shared_items = dose_response.json()["items"]

        assert len(shared_items) == 2

        assert {
            dose["doseId"]
            for dose in shared_items
        } == {
            "a" * 64,
            "b" * 64,
        }

        # Không làm lộ thông tin thuốc ngoài
        # phạm vi DTO được phép chia sẻ.
        for dose in shared_items:
            assert "medicineSnapshot" not in dose
            assert "medicineName" not in dose

        # ==============================================
        # 6. VS NHẬN CẢNH BÁO TRỄ LIỀU
        # ==============================================

        alerts_response = client.get(
            "/api/v1/family/alerts",
            headers=caregiver_headers,
            params={"date": date_param},
        )

        assert alerts_response.status_code == 200

        alerts = alerts_response.json()["items"]

        assert [
            item["doseId"]
            for item in alerts
        ] == ["b" * 64]

        assert alerts[0]["ownerUid"] == OWNER_UID

        # ==============================================
        # 7. NGƯỜI LẠ KHÔNG ĐƯỢC TRUY CẬP
        # ==============================================

        stranger_doses = client.get(
            f"/api/v1/family/members/{link_id}/doses",
            headers=stranger_headers,
            params={"date": date_param},
        )

        assert stranger_doses.status_code == 404

        stranger_alerts = client.get(
            "/api/v1/family/alerts",
            headers=stranger_headers,
            params={
                "date": date_param,
                "linkId": link_id,
            },
        )

        assert stranger_alerts.status_code == 404

        # ==============================================
        # 8. VS KHÔNG ĐƯỢC TỰ THAY ĐỔI QUYỀN
        # ==============================================

        forbidden_update = client.put(
            f"/api/v1/family/members/{link_id}/permissions",
            headers=caregiver_headers,
            json={
                "viewSchedule": True,
                "viewDoseStatus": True,
                "receiveMissedDoseAlerts": False,
            },
        )

        assert forbidden_update.status_code == 403

        # ==============================================
        # 9. AB THU HỒI QUYỀN NHẬN CẢNH BÁO
        # ==============================================

        update = client.put(
            f"/api/v1/family/members/{link_id}/permissions",
            headers=owner_headers,
            json={
                "viewSchedule": True,
                "viewDoseStatus": True,
                "receiveMissedDoseAlerts": False,
            },
        )

        assert update.status_code == 200

        blocked_alert = client.get(
            "/api/v1/family/alerts",
            headers=caregiver_headers,
            params={
                "date": date_param,
                "linkId": link_id,
            },
        )

        assert blocked_alert.status_code == 403

        alerts_after_revoke = client.get(
            "/api/v1/family/alerts",
            headers=caregiver_headers,
            params={"date": date_param},
        )

        assert alerts_after_revoke.status_code == 200
        assert alerts_after_revoke.json()["items"] == []

        # Lịch và liều vẫn được phép xem.
        still_allowed = client.get(
            f"/api/v1/family/members/{link_id}/doses",
            headers=caregiver_headers,
            params={"date": date_param},
        )

        assert still_allowed.status_code == 200

        # ==============================================
        # 10. AB HỦY LIÊN KẾT
        # ==============================================

        revoked = client.delete(
            f"/api/v1/family/members/{link_id}",
            headers=owner_headers,
        )

        assert revoked.status_code == 200
        assert revoked.json()["status"] == "revoked"

        # ==============================================
        # 11. VS MẤT TOÀN BỘ QUYỀN SAU HỦY
        # ==============================================

        schedule_after = client.get(
            f"/api/v1/family/members/{link_id}/schedules",
            headers=caregiver_headers,
        )

        assert schedule_after.status_code == 404

        dose_after = client.get(
            f"/api/v1/family/members/{link_id}/doses",
            headers=caregiver_headers,
            params={"date": date_param},
        )

        assert dose_after.status_code == 404

        alerts_after = client.get(
            "/api/v1/family/alerts",
            headers=caregiver_headers,
            params={
                "date": date_param,
                "linkId": link_id,
            },
        )

        assert alerts_after.status_code == 404

        members_after = client.get(
            "/api/v1/family/members",
            headers=caregiver_headers,
        )

        assert members_after.status_code == 200
        assert members_after.json()["items"] == []


def test_caregiver_reminder_sends_fcm_for_unconfirmed_or_missed_dose(monkeypatch):
    dose_id = "d" * 64
    dose_record = {
        "doseId": dose_id,
        "localDate": TODAY.isoformat(),
        "minuteOfDay": 13 * 60,
        "scheduledAt": datetime(2026, 11, 27, 6, 0, tzinfo=timezone.utc),
        "status": "MISSED",
        "medicineSnapshot": {
            "medicineName": "Metformin",
            "strength": "500",
            "strengthUnit": "mg",
            "dosageForm": "tablet",
        },
    }

    link_snap = Mock()
    link_snap.exists = True
    link_snap.to_dict.return_value = {
        "ownerUid": OWNER_UID,
        "caregiverUid": CAREGIVER_UID,
        "status": "active",
        "permissions": {"viewDoseStatus": True},
    }

    device_snap = Mock()
    device_snap.exists = True
    device_snap.to_dict.return_value = {
        "deviceId": "dev-1",
        "fcmToken": "fcm-owner-token-123",
        "notificationsEnabled": True,
    }

    devices_col = Mock()
    devices_col.stream.return_value = iter([device_snap])
    user_doc = Mock()
    user_doc.collection.return_value = devices_col

    db = Mock()

    def collection_side_effect(name):
        col = Mock()
        if name == "familyLinks":
            col.document.return_value = Mock(get=lambda: link_snap)
        elif name == "users":
            col.document.return_value = user_doc
        return col

    db.collection.side_effect = collection_side_effect
    monkeypatch.setattr(family_shared.family, "get_firestore_client", lambda: db)
    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "get_dose",
        lambda user, target_id: dose_record if target_id == dose_id else None,
    )

    sent_messages = []

    def fake_send_fcm(*, token, title, body, data):
        sent_messages.append({
            "token": token,
            "title": title,
            "body": body,
            "data": data,
        })
        return "msg-1"

    monkeypatch.setattr(family_shared, "send_fcm_notification", fake_send_fcm)

    response = Response()
    result = family_shared.send_caregiver_reminder(
        link_id=LINK_ID,
        payload=family_shared.CaregiverReminderRequest(doseId=dose_id),
        user=CurrentUser(uid=CAREGIVER_UID),
        response=response,
    )

    assert response.headers["cache-control"] == "no-store"
    assert result.status == "sent"
    assert result.sentCount == 1
    assert result.doseId == dose_id
    assert result.title == "Lời nhắc từ người thân"
    assert (
        result.body
        == "Người chăm sóc vừa gửi lời nhắc: Bạn có liều Metformin 500 mg lúc 13:00 chưa được xác nhận. Hãy kiểm tra tình trạng uống thuốc nhé."
    )
    assert len(sent_messages) == 1
    assert sent_messages[0]["token"] == "fcm-owner-token-123"
    assert sent_messages[0]["data"]["doseId"] == dose_id


def test_caregiver_reminder_rejects_taken_dose_without_sending_fcm(monkeypatch):
    mock_family_link(
        monkeypatch,
        permissions={"viewDoseStatus": True},
    )
    dose_id = "e" * 64
    monkeypatch.setattr(
        family_shared.MedicationRepository,
        "get_dose",
        lambda user, target_id: {
            "doseId": dose_id,
            "status": "TAKEN",
            "minuteOfDay": 8 * 60,
            "medicineSnapshot": {"medicineName": "Metformin"},
        },
    )

    def forbidden_fcm(**kwargs):
        pytest.fail("FCM must not be sent for a TAKEN dose")

    monkeypatch.setattr(family_shared, "send_fcm_notification", forbidden_fcm)

    with pytest.raises(HTTPException) as exc:
        family_shared.send_caregiver_reminder(
            link_id=LINK_ID,
            payload=family_shared.CaregiverReminderRequest(doseId=dose_id),
            user=CurrentUser(uid=CAREGIVER_UID),
            response=Response(),
        )

    assert exc.value.status_code == 409
    assert exc.value.detail["code"] == "dose_already_taken"


def test_caregiver_reminder_requires_permission_and_caregiver_role(monkeypatch):
    mock_family_link(
        monkeypatch,
        permissions={"viewDoseStatus": False},
    )

    with pytest.raises(HTTPException) as exc_perm:
        family_shared.send_caregiver_reminder(
            link_id=LINK_ID,
            payload=family_shared.CaregiverReminderRequest(localDate=TODAY),
            user=CurrentUser(uid=CAREGIVER_UID),
            response=Response(),
        )
    assert exc_perm.value.status_code == 403

    with pytest.raises(HTTPException) as exc_owner:
        family_shared.send_caregiver_reminder(
            link_id=LINK_ID,
            payload=family_shared.CaregiverReminderRequest(localDate=TODAY),
            user=CurrentUser(uid=OWNER_UID),
            response=Response(),
        )
    assert exc_owner.value.status_code == 403

    with pytest.raises(HTTPException) as exc_stranger:
        family_shared.send_caregiver_reminder(
            link_id=LINK_ID,
            payload=family_shared.CaregiverReminderRequest(localDate=TODAY),
            user=CurrentUser(uid="stranger-001"),
            response=Response(),
        )
    assert exc_stranger.value.status_code == 404

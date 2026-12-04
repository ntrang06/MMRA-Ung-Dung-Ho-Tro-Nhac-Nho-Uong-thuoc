"""Endpoint-level tests for Admin roster management using fake Firebase SDKs."""

from copy import deepcopy
from datetime import datetime, timezone
from types import SimpleNamespace

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.api import deps
from app.api.v1.endpoints import admin, admin_members
from app.api.v1 import shared


class FakeSnapshot:
    def __init__(self, doc_id, data):
        self.id = doc_id
        self._data = deepcopy(data) if data is not None else None
        self.exists = data is not None

    def to_dict(self):
        return deepcopy(self._data)


class FakeFirestore:
    def __init__(self, initial=None):
        self.data = deepcopy(initial or {})
        self.collections_read = []
        self.fail_audit_set = False
        self.fail_audit_update = False

    def collection(self, name):
        self.collections_read.append(name)
        owner = self

        class Collection:
            def document(self, doc_id):
                class Document:
                    id = doc_id

                    def get(self, *args, **kwargs):
                        return FakeSnapshot(doc_id, owner.data.setdefault(name, {}).get(doc_id))

                    def set(self, value):
                        if name == "adminAuditLogs" and owner.fail_audit_set:
                            raise RuntimeError("fake audit write failure")
                        owner.data.setdefault(name, {})[doc_id] = deepcopy(value)

                    def update(self, value):
                        if name == "adminAuditLogs" and owner.fail_audit_update:
                            raise RuntimeError("fake audit completion failure")
                        owner.data.setdefault(name, {})[doc_id].update(deepcopy(value))

                    def delete(self):
                        owner.data.setdefault(name, {}).pop(doc_id, None)

                return Document()

            def stream(self):
                return iter(FakeSnapshot(key, val) for key, val in owner.data.setdefault(name, {}).items())

        return Collection()


class FakeAuthUser:
    def __init__(self, uid, email, display_name, custom_claims=None, disabled=False):
        self.uid = uid
        self.email = email
        self.display_name = display_name
        self.custom_claims = deepcopy(custom_claims)
        self.disabled = disabled
        self.email_verified = False
        self.metadata = None


@pytest.fixture
def admin_api(monkeypatch):
    test_app = FastAPI()
    test_app.include_router(admin.router)
    test_app.include_router(admin_members.router)
    now = datetime.now(timezone.utc)
    db = FakeFirestore({
        "adminMembers": {
            "owner-uid": {"uid": "owner-uid", "role": "super_admin", "status": "active"},
            "admin-uid": {"uid": "admin-uid", "role": "admin", "status": "active"},
        },
        "adminAuditLogs": {
            "business-1": {"actorUid": "admin-uid", "action": "UPDATE_CATALOG", "resourceType": "medicineCatalog", "resourceId": "m1", "createdAt": now},
            "role-1": {"actorUid": "owner-uid", "targetUid": "admin-uid", "action": "DEACTIVATE_ADMIN", "result": "success", "createdAt": now},
            "legacy-role-missing-target": {"actorUid": "owner-uid", "action": "GRANT_ADMIN", "result": "success", "createdAt": now},
            "categorized-role-unknown-action": {"actorUid": "owner-uid", "category": "admin_role_management", "action": "FUTURE_ROLE_ACTION", "result": "pending", "createdAt": now},
            "business-with-target": {"actorUid": "admin-uid", "targetUid": "business-record", "action": "EXPORT_REPORT", "resourceType": "reports", "resourceId": "r1", "createdAt": now},
            "unknown-business": {"actorUid": "admin-uid", "action": "UNKNOWN_BUSINESS_ACTION", "resourceType": "reports", "resourceId": "r2", "createdAt": now},
        },
        "users": {"admin-uid": {"profile": True}},
    })
    auth_users = {
        uid: FakeAuthUser(uid, f"{uid}@example.test", uid.title(), {"tenant": "kept"})
        for uid in ("owner-uid", "admin-uid", "new-uid")
    }
    claims_writes = []
    disabled_updates = []
    tokens = {
        "owner-token": {"uid": "owner-uid"},
        "admin-token": {"uid": "admin-uid"},
        "inactive-token": {"uid": "inactive-uid"},
        "mismatch-token": {"uid": "rogue-super-uid"},
    }
    db.data["adminMembers"]["rogue-super-uid"] = {"uid": "rogue-super-uid", "role": "super_admin", "status": "active"}
    db.data["adminMembers"]["inactive-uid"] = {"uid": "inactive-uid", "role": "admin", "status": "inactive"}

    monkeypatch.setattr(deps, "get_firebase_app", lambda: object())
    monkeypatch.setattr(deps.auth, "verify_id_token", lambda token, **kwargs: tokens[token])
    monkeypatch.setattr(deps, "get_settings", lambda: type("Settings", (), {"super_admin_uid": "owner-uid"})())
    monkeypatch.setattr(shared, "get_firestore_client", lambda: db)
    monkeypatch.setattr(admin, "get_firestore_client", lambda: db)
    monkeypatch.setattr(admin_members, "get_firestore_client", lambda: db)

    def get_user(uid):
        from firebase_admin import auth as firebase_auth
        if uid not in auth_users:
            raise firebase_auth.UserNotFoundError("missing")
        return auth_users[uid]

    def get_user_by_email(email):
        return get_user(next((uid for uid, record in auth_users.items() if record.email == email), "missing"))

    monkeypatch.setattr(admin_members.auth, "get_user", get_user)
    monkeypatch.setattr(admin_members.auth, "get_user_by_email", get_user_by_email)
    monkeypatch.setattr(admin_members.auth, "set_custom_user_claims", lambda uid, claims: claims_writes.append((uid, deepcopy(claims))) or setattr(auth_users[uid], "custom_claims", deepcopy(claims)))
    monkeypatch.setattr(admin_members.auth, "update_user", lambda *args, **kwargs: disabled_updates.append((args, kwargs)))

    return TestClient(test_app), db, auth_users, claims_writes, disabled_updates


def test_super_admin_grants_existing_auth_user_and_audits_verified_actor(admin_api):
    client, db, auth_users, claims_writes, _ = admin_api
    response = client.post(
        "/admin/management/members",
        headers={"Authorization": "Bearer owner-token"},
        json={"uid": "new-uid", "confirmed": True},
    )
    assert response.status_code == 201
    assert db.data["adminMembers"]["new-uid"]["role"] == "admin"
    assert db.data["adminMembers"]["new-uid"]["uid"] == "new-uid"
    assert claims_writes[-1] == ("new-uid", {"tenant": "kept", "admin": True})
    audit = next(item for item in db.data["adminAuditLogs"].values() if item.get("targetUid") == "new-uid")
    assert audit["actorUid"] == "owner-uid"
    assert audit["action"] == "GRANT_ADMIN"
    assert audit["result"] == "success"
    assert audit["category"] == "admin_role_management"
    assert auth_users["new-uid"].uid == "new-uid"
    logs = client.get("/admin/audit-logs?limit=50", headers={"Authorization": "Bearer owner-token"})
    summary = client.get("/admin/summary", headers={"Authorization": "Bearer owner-token"})
    assert logs.status_code == summary.status_code == 200
    assert any(item["action"] == "GRANT_ADMIN" and item["resourceId"] == "new-uid" for item in logs.json()["items"])
    assert summary.json()["totalAuditLogs"] == logs.json()["total"]


def test_audit_list_and_summary_use_same_role_visibility_and_pagination(admin_api):
    client, _, _, _, _ = admin_api
    regular_headers = {"Authorization": "Bearer admin-token"}
    super_headers = {"Authorization": "Bearer owner-token"}

    regular_logs = client.get("/admin/audit-logs?limit=2&offset=0", headers=regular_headers)
    regular_next = client.get("/admin/audit-logs?limit=2&offset=2", headers=regular_headers)
    regular_summary = client.get("/admin/summary", headers=regular_headers)
    super_logs = client.get("/admin/audit-logs?limit=20", headers=super_headers)
    super_summary = client.get("/admin/summary", headers=super_headers)

    assert regular_logs.status_code == regular_next.status_code == regular_summary.status_code == 200
    assert regular_logs.json()["total"] == regular_summary.json()["totalAuditLogs"] == 3
    assert len(regular_logs.json()["items"]) == 2
    assert len(regular_next.json()["items"]) == 1
    assert all(item["action"] not in {"GRANT_ADMIN", "DEACTIVATE_ADMIN", "FUTURE_ROLE_ACTION"} for item in regular_logs.json()["items"] + regular_next.json()["items"])

    assert super_logs.status_code == super_summary.status_code == 200
    assert super_logs.json()["total"] == super_summary.json()["totalAuditLogs"] == 6
    role_entry = next(item for item in super_logs.json()["items"] if item["action"] == "DEACTIVATE_ADMIN")
    assert role_entry["resourceType"] == "adminMembers"
    assert role_entry["resourceId"] == "admin-uid"
    assert role_entry["result"] == "success"


def test_user_names_resolve_consistently_from_profile_auth_and_name_parts(admin_api, monkeypatch):
    client, db, auth_users, _, _ = admin_api
    auth_users["admin-uid"].metadata = SimpleNamespace(creation_timestamp=1_700_000_000_000, last_sign_in_timestamp=1_710_000_000_000)
    auth_users["normal-uid"] = FakeAuthUser("normal-uid", "normal@example.test", "Auth Normal")
    auth_users["auth-only-uid"] = FakeAuthUser("auth-only-uid", "auth@example.test", "Auth Only")
    auth_users["nameless-uid"] = FakeAuthUser("nameless-uid", "nameless@example.test", None)
    auth_users["split-name-uid"] = FakeAuthUser("split-name-uid", "split@example.test", None)
    auth_users["inactive-admin-uid"] = FakeAuthUser("inactive-admin-uid", "inactive-admin@example.test", "Inactive Admin")
    db.data["adminMembers"]["inactive-admin-uid"] = {"uid": "inactive-admin-uid", "role": "admin", "status": "inactive"}
    db.data["users"] = {
        "admin-uid": {"displayName": "Firestore Admin", "email": "admin-uid@example.test"},
        "normal-uid": {"fullName": "Firestore Normal Full Name"},
        "split-name-uid": {"firstName": "Nguyen", "lastName": "Van A"},
    }
    listed_users = [
        auth_users[uid]
        for uid in ("admin-uid", "normal-uid", "auth-only-uid", "nameless-uid", "split-name-uid", "inactive-admin-uid")
    ]
    monkeypatch.setattr(admin.firebase_auth, "list_users", lambda: SimpleNamespace(users=listed_users))

    headers = {"Authorization": "Bearer admin-token"}
    list_response = client.get("/admin/users", headers=headers)
    assert list_response.status_code == 200
    users_by_uid = {item["uid"]: item for item in list_response.json()["items"]}

    assert users_by_uid["admin-uid"]["displayName"] == "Firestore Admin"
    assert users_by_uid["admin-uid"]["isAdmin"] is True
    assert users_by_uid["admin-uid"]["role"] == "admin"
    assert users_by_uid["admin-uid"]["status"] == "active"
    assert users_by_uid["admin-uid"]["createdAt"] == "2023-11-14T22:13:20Z"
    assert users_by_uid["admin-uid"]["lastSignInAt"] == "2024-03-09T16:00:00Z"
    assert users_by_uid["normal-uid"]["displayName"] == "Firestore Normal Full Name"
    assert users_by_uid["normal-uid"]["isAdmin"] is False
    assert users_by_uid["auth-only-uid"]["displayName"] == "Auth Only"
    assert users_by_uid["nameless-uid"]["displayName"] is None
    assert users_by_uid["nameless-uid"]["createdAt"] is None
    assert users_by_uid["nameless-uid"]["lastSignInAt"] is None
    assert users_by_uid["inactive-admin-uid"]["role"] == "admin"
    assert users_by_uid["inactive-admin-uid"]["adminStatus"] == "inactive"
    assert users_by_uid["inactive-admin-uid"]["isAdmin"] is False
    assert users_by_uid["split-name-uid"]["displayName"] == "Nguyen Van A"

    detail = client.get("/admin/users/normal-uid", headers=headers)
    assert detail.status_code == 200
    assert detail.json()["displayName"] == users_by_uid["normal-uid"]["displayName"]
    admin_detail = client.get("/admin/users/admin-uid", headers=headers)
    assert admin_detail.status_code == 200
    assert admin_detail.json()["createdAt"] == users_by_uid["admin-uid"]["createdAt"]
    assert admin_detail.json()["lastSignInAt"] == users_by_uid["admin-uid"]["lastSignInAt"]


@pytest.mark.parametrize("body", [
    {"uid": "new-uid", "confirmed": True},
    {"uid": "owner-uid", "confirmed": True},
    {"uid": "new-uid", "confirmed": True, "role": "super_admin"},
])
def test_admin_cannot_grant_and_self_or_super_admin_promotion_is_rejected(admin_api, body):
    client, db, _, claims_writes, _ = admin_api
    response = client.post("/admin/management/members", headers={"Authorization": "Bearer admin-token"}, json=body)
    assert response.status_code == 403
    assert db.data["adminMembers"].get("new-uid") is None
    assert claims_writes == []


def test_super_admin_cannot_grant_self_and_role_field_is_rejected(admin_api):
    client, db, _, claims_writes, _ = admin_api
    self_response = client.post("/admin/management/members", headers={"Authorization": "Bearer owner-token"}, json={"uid": "owner-uid", "confirmed": True})
    promotion = client.post("/admin/management/members", headers={"Authorization": "Bearer owner-token"}, json={"uid": "new-uid", "confirmed": True, "role": "super_admin"})
    assert self_response.status_code == 400
    assert promotion.status_code == 422
    assert db.data["adminMembers"].get("new-uid") is None
    assert claims_writes == []


@pytest.mark.parametrize("method,path,body", [
    ("post", "/admin/management/members", {"uid": "new-uid", "confirmed": True}),
    ("patch", "/admin/management/members/admin-uid/status", {"status": "active"}),
    ("patch", "/admin/management/members/admin-uid/status", {"status": "inactive"}),
    ("delete", "/admin/management/members/admin-uid", None),
])
def test_uid_mismatch_super_admin_cannot_call_any_role_mutation(admin_api, method, path, body):
    client, db, _, claims_writes, _ = admin_api
    before_roster = deepcopy(db.data["adminMembers"])
    before_audit = deepcopy(db.data["adminAuditLogs"])
    response = client.request(method, path, headers={"Authorization": "Bearer mismatch-token"}, json=body)
    assert response.status_code == 403
    assert db.data["adminMembers"] == before_roster
    assert db.data["adminAuditLogs"] == before_audit
    assert claims_writes == []


@pytest.mark.parametrize("operation", ["grant", "activate", "deactivate", "revoke"])
def test_initial_audit_failure_prevents_role_mutation(admin_api, operation):
    client, db, _, claims_writes, _ = admin_api
    before_roster = deepcopy(db.data["adminMembers"])
    before_audit = deepcopy(db.data["adminAuditLogs"])
    db.fail_audit_set = True
    headers = {"Authorization": "Bearer owner-token"}
    if operation == "grant":
        response = client.post("/admin/management/members", headers=headers, json={"uid": "new-uid", "confirmed": True})
    elif operation == "activate":
        response = client.patch("/admin/management/members/admin-uid/status", headers=headers, json={"status": "active"})
    elif operation == "deactivate":
        response = client.patch("/admin/management/members/admin-uid/status", headers=headers, json={"status": "inactive"})
    else:
        response = client.delete("/admin/management/members/admin-uid", headers=headers)
    assert response.status_code == 503
    assert response.json()["detail"]["code"] == "audit_write_failed"
    assert response.json()["detail"]["auditStatus"] == "failed"
    assert db.data["adminMembers"] == before_roster
    assert db.data["adminAuditLogs"] == before_audit
    assert claims_writes == []


@pytest.mark.parametrize("operation", ["grant", "activate", "deactivate", "revoke"])
def test_claims_failure_is_reported_separately_and_audited(admin_api, monkeypatch, operation):
    client, db, _, _, _ = admin_api
    monkeypatch.setattr(admin_members.auth, "set_custom_user_claims", lambda *args, **kwargs: (_ for _ in ()).throw(RuntimeError("fake claims failure")))
    headers = {"Authorization": "Bearer owner-token"}
    if operation == "grant":
        response = client.post("/admin/management/members", headers=headers, json={"uid": "new-uid", "confirmed": True})
        target = "new-uid"
    elif operation == "activate":
        response = client.patch("/admin/management/members/admin-uid/status", headers=headers, json={"status": "active"})
        target = "admin-uid"
    elif operation == "deactivate":
        response = client.patch("/admin/management/members/admin-uid/status", headers=headers, json={"status": "inactive"})
        target = "admin-uid"
    else:
        response = client.delete("/admin/management/members/admin-uid", headers=headers)
        target = "admin-uid"
    assert response.status_code == 503
    detail = response.json()["detail"]
    assert detail["code"] == "claims_sync_failed"
    assert detail["claimsSyncStatus"] == "failed"
    assert detail["auditStatus"] == "recorded"
    audit = next(item for item in db.data["adminAuditLogs"].values() if item.get("targetUid") == target and item.get("category") == "admin_role_management")
    assert audit["result"] == "claims_sync_failed"
    assert audit["claimsSyncStatus"] == "failed"


@pytest.mark.parametrize("operation", ["grant", "activate", "deactivate", "revoke"])
def test_audit_completion_failure_does_not_misreport_claims_failure(admin_api, operation):
    client, db, _, claims_writes, _ = admin_api
    db.fail_audit_update = True
    headers = {"Authorization": "Bearer owner-token"}
    if operation == "grant":
        response = client.post("/admin/management/members", headers=headers, json={"uid": "new-uid", "confirmed": True})
        target = "new-uid"
    elif operation == "activate":
        response = client.patch("/admin/management/members/admin-uid/status", headers=headers, json={"status": "active"})
        target = "admin-uid"
    elif operation == "deactivate":
        response = client.patch("/admin/management/members/admin-uid/status", headers=headers, json={"status": "inactive"})
        target = "admin-uid"
    else:
        response = client.delete("/admin/management/members/admin-uid", headers=headers)
        target = "admin-uid"
    assert response.status_code in {200, 201}
    assert response.json()["auditStatus"] == "pending"
    assert claims_writes
    audit = next(item for item in db.data["adminAuditLogs"].values() if item.get("targetUid") == target and item.get("category") == "admin_role_management")
    assert audit["result"] == "pending"
    assert audit["auditStatus"] == "pending"


def test_super_admin_activates_and_deactivates_without_disabling_auth(admin_api):
    client, db, auth_users, claims_writes, disabled_updates = admin_api
    for desired, action in (("inactive", "DEACTIVATE_ADMIN"), ("active", "ACTIVATE_ADMIN")):
        response = client.patch("/admin/management/members/admin-uid/status", headers={"Authorization": "Bearer owner-token"}, json={"status": desired})
        assert response.status_code == 200
        assert db.data["adminMembers"]["admin-uid"]["status"] == desired
        audit = next(item for item in reversed(list(db.data["adminAuditLogs"].values())) if item.get("targetUid") == "admin-uid" and item["action"] == action)
        assert audit["actorUid"] == "owner-uid"
        assert audit["result"] == "success"
    assert auth_users["admin-uid"].disabled is False
    assert disabled_updates == []
    assert [uid for uid, _ in claims_writes] == ["admin-uid", "admin-uid"]


@pytest.mark.parametrize("method,path,body", [
    ("patch", "/admin/management/members/admin-uid/status", {"status": "inactive"}),
    ("delete", "/admin/management/members/admin-uid", None),
])
def test_admin_cannot_change_roster_status_or_revoke(admin_api, method, path, body):
    client, db, _, claims_writes, _ = admin_api
    before = deepcopy(db.data["adminMembers"])
    response = client.request(method, path, headers={"Authorization": "Bearer admin-token"}, json=body)
    assert response.status_code == 403
    assert db.data["adminMembers"] == before
    assert claims_writes == []


@pytest.mark.parametrize("method,path,body", [
    ("patch", "/admin/management/members/owner-uid/status", {"status": "inactive"}),
    ("delete", "/admin/management/members/owner-uid", None),
])
def test_super_admin_cannot_self_deactivate_or_revoke(admin_api, method, path, body):
    client, db, _, claims_writes, _ = admin_api
    before = deepcopy(db.data["adminMembers"]["owner-uid"])
    response = client.request(method, path, headers={"Authorization": "Bearer owner-token"}, json=body)
    assert response.status_code == 400
    assert db.data["adminMembers"]["owner-uid"] == before
    assert claims_writes == []


def test_revoke_only_deletes_admin_roster_and_web_admin_claims(admin_api):
    client, db, auth_users, claims_writes, _ = admin_api
    response = client.delete("/admin/management/members/admin-uid", headers={"Authorization": "Bearer owner-token"})
    assert response.status_code == 200
    assert "admin-uid" not in db.data["adminMembers"]
    assert auth_users["admin-uid"].uid == "admin-uid"
    assert db.data["users"]["admin-uid"] == {"profile": True}
    assert all(name not in db.collections_read for name in ("devices", "users/admin-uid/devices"))
    assert claims_writes[-1] == ("admin-uid", {"tenant": "kept"})
    audit = next(item for item in db.data["adminAuditLogs"].values() if item.get("targetUid") == "admin-uid" and item["action"] == "REVOKE_ADMIN")
    assert audit["actorUid"] == "owner-uid" and audit["result"] == "success"


def test_lookup_is_super_admin_only_and_never_creates_auth_user(admin_api):
    client, _, auth_users, _, _ = admin_api
    before = set(auth_users)
    admin_response = client.get("/admin/management/accounts/lookup?email=new-uid%40example.test", headers={"Authorization": "Bearer admin-token"})
    owner_response = client.get("/admin/management/accounts/lookup?email=new-uid%40example.test", headers={"Authorization": "Bearer owner-token"})
    missing = client.get("/admin/management/accounts/lookup?email=missing%40example.test", headers={"Authorization": "Bearer owner-token"})
    assert admin_response.status_code == 403
    assert owner_response.status_code == 200 and owner_response.json()["uid"] == "new-uid"
    assert missing.status_code == 404
    assert set(auth_users) == before


def test_audit_visibility_is_super_admin_only_for_role_management_events(admin_api):
    client, _, _, _, _ = admin_api
    admin_response = client.get("/admin/audit-logs", headers={"Authorization": "Bearer admin-token"})
    owner_response = client.get("/admin/management/management-audit-logs", headers={"Authorization": "Bearer owner-token"})
    denied_response = client.get("/admin/management/management-audit-logs", headers={"Authorization": "Bearer admin-token"})
    assert admin_response.status_code == 200
    admin_actions = {item["action"] for item in admin_response.json()["items"]}
    assert admin_actions == {"UPDATE_CATALOG", "EXPORT_REPORT", "UNKNOWN_BUSINESS_ACTION"}
    assert "GRANT_ADMIN" not in admin_actions
    assert owner_response.status_code == 200
    assert any(item["action"] == "DEACTIVATE_ADMIN" and item["actorUid"] == "owner-uid" and item["targetUid"] == "admin-uid" for item in owner_response.json()["items"])
    assert any(item["action"] == "GRANT_ADMIN" and "targetUid" not in item for item in owner_response.json()["items"])
    assert any(item.get("category") == "admin_role_management" and item["action"] == "FUTURE_ROLE_ACTION" for item in owner_response.json()["items"])
    assert denied_response.status_code == 403


def test_admin_me_reports_super_admin_only_for_configured_uid(admin_api):
    client, _, _, _, _ = admin_api
    owner = client.get("/admin/me", headers={"Authorization": "Bearer owner-token"})
    rogue = client.get("/admin/me", headers={"Authorization": "Bearer mismatch-token"})
    inactive = client.get("/admin/me", headers={"Authorization": "Bearer inactive-token"})
    assert owner.status_code == 200 and owner.json()["isSuperAdmin"] is True
    assert rogue.status_code == 200 and rogue.json()["role"] == "admin" and rogue.json()["isSuperAdmin"] is False
    assert inactive.status_code == 403


@pytest.mark.parametrize("roster_state,expected_me_status", [
    ("missing", 403),
    ("inactive", 403),
    ("wrong_role", 200),
])
def test_configured_uid_without_active_super_admin_roster_is_not_super_admin(admin_api, roster_state, expected_me_status):
    client, db, _, _, _ = admin_api
    if roster_state == "missing":
        del db.data["adminMembers"]["owner-uid"]
    elif roster_state == "inactive":
        db.data["adminMembers"]["owner-uid"]["status"] = "inactive"
    else:
        db.data["adminMembers"]["owner-uid"]["role"] = "admin"

    headers = {"Authorization": "Bearer owner-token"}
    me = client.get("/admin/me", headers=headers)
    management = client.get("/admin/management/members", headers=headers)
    assert me.status_code == expected_me_status
    assert management.status_code == 403
    if roster_state == "wrong_role":
        assert me.json()["role"] == "admin"
        assert me.json()["isSuperAdmin"] is False


def test_invalid_token_is_rejected_by_admin_management_endpoint(admin_api, monkeypatch):
    client, _, _, _, _ = admin_api
    from firebase_admin import auth as firebase_auth
    monkeypatch.setattr(deps.auth, "verify_id_token", lambda *args, **kwargs: (_ for _ in ()).throw(firebase_auth.RevokedIdTokenError("revoked")))
    response = client.get("/admin/management/members", headers={"Authorization": "Bearer revoked-token"})
    assert response.status_code == 401

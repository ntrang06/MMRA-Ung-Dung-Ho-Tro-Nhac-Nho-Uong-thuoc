import pytest
from fastapi import HTTPException
from fastapi.security import HTTPAuthorizationCredentials

from app.api import deps
from app.api.v1 import shared


class Snapshot:
    def __init__(self, data):
        self.exists = data is not None
        self.data = data

    def to_dict(self):
        return self.data


def setup(monkeypatch, token_claims, roster):
    monkeypatch.setattr(deps, "get_firebase_app", lambda: object())
    monkeypatch.setattr(deps.auth, "verify_id_token", lambda *args, **kwargs: token_claims)

    class Ref:
        def get(self):
            return Snapshot(roster)

    class Collection:
        def document(self, uid):
            assert uid == token_claims["uid"]
            return Ref()

    class DB:
        def collection(self, name):
            assert name == "adminMembers"
            return Collection()

    monkeypatch.setattr(shared, "get_firestore_client", lambda: DB())
    return deps.get_current_user(HTTPAuthorizationCredentials(scheme="Bearer", credentials="valid"))


def test_active_admin_roster_grants_access_even_without_claim(monkeypatch):
    user = setup(monkeypatch, {"uid": "admin-1"}, {"uid": "admin-1", "role": "admin", "status": "active"})
    authorized = deps.get_admin_user(user)
    assert authorized.is_admin is True
    assert authorized.role == "admin"


@pytest.mark.parametrize("roster", [None, {"uid": "admin-1", "role": "admin", "status": "inactive"}, {"uid": "admin-1", "role": "user", "status": "active"}])
def test_claim_never_grants_access_without_active_admin_roster(monkeypatch, roster):
    user = setup(monkeypatch, {"uid": "admin-1", "admin": True}, roster)
    with pytest.raises(HTTPException) as error:
        deps.get_admin_user(user)
    assert error.value.status_code == 403


def test_super_admin_requires_configured_uid_and_roster(monkeypatch):
    user = setup(monkeypatch, {"uid": "owner-1", "superAdmin": True}, {"uid": "owner-1", "role": "super_admin", "status": "active"})
    monkeypatch.setattr(deps, "get_settings", lambda: type("Settings", (), {"super_admin_uid": "owner-1"})())
    assert deps.get_super_admin_user(user).is_super_admin is True
    monkeypatch.setattr(deps, "get_settings", lambda: type("Settings", (), {"super_admin_uid": "another-uid"})())
    with pytest.raises(HTTPException) as error:
        deps.get_super_admin_user(user)
    assert error.value.status_code == 403


@pytest.mark.parametrize("roster", [
    None,
    {"uid": "owner-1", "role": "super_admin", "status": "inactive"},
    {"uid": "owner-1", "role": "admin", "status": "active"},
])
def test_configured_uid_requires_existing_active_super_admin_roster(monkeypatch, roster):
    user = setup(monkeypatch, {"uid": "owner-1"}, roster)
    monkeypatch.setattr(deps, "get_settings", lambda: type("Settings", (), {"super_admin_uid": "owner-1"})())
    with pytest.raises(HTTPException) as error:
        deps.get_super_admin_user(user)
    assert error.value.status_code == 403


def test_other_uid_with_active_super_admin_roster_is_only_admin(monkeypatch):
    user = setup(monkeypatch, {"uid": "rogue-1"}, {"uid": "rogue-1", "role": "super_admin", "status": "active"})
    monkeypatch.setattr(deps, "get_settings", lambda: type("Settings", (), {"super_admin_uid": "owner-1"})())
    ordinary_admin = deps.get_admin_user(user)
    assert ordinary_admin.role == "admin"
    assert ordinary_admin.is_super_admin is False
    with pytest.raises(HTTPException) as error:
        deps.get_super_admin_user(user)
    assert error.value.status_code == 403

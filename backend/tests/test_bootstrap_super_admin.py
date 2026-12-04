import unittest
from datetime import datetime, timezone
from types import SimpleNamespace

from scripts.bootstrap_super_admin import (
    BootstrapError,
    BootstrapSettings,
    run_bootstrap,
)


UID = "owner-uid"
EMAIL = "owner@example.test"
PROJECT = "mmra-dev"


class FakeSnapshot:
    def __init__(self, data):
        self.exists = data is not None
        self._data = dict(data) if data is not None else None

    def to_dict(self):
        return dict(self._data) if self._data is not None else None


class FakeDoc:
    def __init__(self, db, collection, uid):
        self.db, self.collection, self.id = db, collection, uid

    def get(self):
        self.db.reads.append((self.collection, self.id))
        return FakeSnapshot(self.db.store.setdefault(self.collection, {}).get(self.id))

    def create(self, data):
        self.db.writes.append(("create", self.collection, self.id))
        records = self.db.store.setdefault(self.collection, {})
        if self.id in records:
            raise RuntimeError("already exists")
        records[self.id] = dict(data)

    def update(self, updates):
        self.db.writes.append(("update", self.collection, self.id, dict(updates)))
        if self.db.fail_next_update:
            self.db.fail_next_update = False
            raise RuntimeError("simulated Firestore update failure")
        self.db.store[self.collection][self.id].update(updates)


class FakeCollection:
    def __init__(self, db, name):
        self.db, self.name = db, name

    def document(self, uid):
        return FakeDoc(self.db, self.name, uid)

    def stream(self):
        self.db.reads.append((self.name, "stream"))
        return [
            SimpleNamespace(id=uid, to_dict=lambda item=dict(value): dict(item))
            for uid, value in self.db.store.setdefault(self.name, {}).items()
        ]


class FakeDB:
    def __init__(self, store=None):
        self.store = store or {"adminMembers": {}}
        self.reads = []
        self.writes = []
        self.fail_next_update = False

    def collection(self, name):
        self.reads.append(("collection", name))
        return FakeCollection(self, name)


class FakeAuth:
    class UserNotFoundError(Exception):
        pass

    def __init__(self, custom_claims=None, change_email_on_get_call=None):
        self.users = {UID: SimpleNamespace(uid=UID, email=EMAIL, display_name="Project Owner", custom_claims=custom_claims)}
        self.set_calls = []
        self.fail_next_claim_write = False
        self.get_user_calls = 0
        self.change_email_on_get_call = change_email_on_get_call

    def get_user(self, uid, app=None):
        self.get_user_calls += 1
        if uid not in self.users:
            raise self.UserNotFoundError()
        user = self.users[uid]
        if self.get_user_calls == self.change_email_on_get_call:
            user.email = "changed@example.test"
        return SimpleNamespace(**vars(user))

    def set_custom_user_claims(self, uid, claims, app=None):
        self.set_calls.append((uid, dict(claims)))
        if self.fail_next_claim_write:
            self.fail_next_claim_write = False
            raise RuntimeError("simulated claims service failure")
        self.users[uid].custom_claims = dict(claims)


class FakeFirebase:
    def __init__(self, *, roster=None, claims=None, project_id=PROJECT, other_super_admin=False,
                 other_super_admin_status="active", change_email_on_get_call=None):
        members = {UID: dict(roster)} if roster else {}
        if other_super_admin:
            members["other-uid"] = {"uid": "other-uid", "role": "super_admin", "status": other_super_admin_status}
        self.db = FakeDB({"adminMembers": members})
        self.auth = FakeAuth(claims, change_email_on_get_call)
        self.firestore = SimpleNamespace(client=lambda app=None: self.db)
        self.credentials = SimpleNamespace(
            Certificate=lambda path: ("certificate", path),
            ApplicationDefault=lambda: "adc",
        )
        self.app = SimpleNamespace(project_id=project_id)

    def get_app(self):
        return self.app

    def initialize_app(self, credential, options):
        return self.app


def settings(uid=UID, project_id=PROJECT):
    return BootstrapSettings(project_id, None, uid)


def run(firebase, *, apply=False, email=EMAIL, uid=UID, expected=PROJECT, confirm=True):
    return run_bootstrap(
        uid=uid,
        expected_project_id=expected,
        apply=apply,
        confirm_email=email if confirm else "wrong@example.test",
        settings=settings(),
        firebase=firebase,
        input_fn=lambda _prompt: f"BOOTSTRAP {UID}",
        output=lambda _message: None,
    )


class BootstrapTests(unittest.TestCase):
    def test_dry_run_has_no_write_calls(self):
        firebase = FakeFirebase(claims={"admin": True, "theme": "night"})
        self.assertEqual(run(firebase), "would-create")
        self.assertEqual(firebase.db.writes, [])
        self.assertEqual(firebase.auth.set_calls, [])

    def test_bootstrap_creates_pending_roster_then_syncs_claims(self):
        firebase = FakeFirebase(claims={"admin": True, "custom": {"x": 1}})
        self.assertEqual(run(firebase, apply=True), "created")
        member = firebase.db.store["adminMembers"][UID]
        self.assertEqual(member["claimsSyncStatus"], "synced")
        self.assertEqual(member["role"], "super_admin")
        self.assertEqual(member["status"], "active")
        self.assertEqual(firebase.auth.set_calls[0][1], {"admin": True, "superAdmin": True, "custom": {"x": 1}})
        self.assertEqual([entry[0] for entry in firebase.db.writes], ["create", "update"])

    def test_claim_failure_keeps_pending_then_apply_recovers(self):
        firebase = FakeFirebase(claims={"unrelated": "preserved"})
        firebase.auth.fail_next_claim_write = True
        with self.assertRaisesRegex(BootstrapError, "remains pending"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.store["adminMembers"][UID]["claimsSyncStatus"], "pending")
        created_at = firebase.db.store["adminMembers"][UID]["createdAt"]
        created_by = firebase.db.store["adminMembers"][UID]["createdByUid"]
        writes_before = len(firebase.db.writes)
        self.assertEqual(run(firebase, apply=True), "recovered")
        self.assertEqual(len([w for w in firebase.db.writes if w[0] == "create"]), 1)
        self.assertEqual(firebase.db.store["adminMembers"][UID]["createdAt"], created_at)
        self.assertEqual(firebase.db.store["adminMembers"][UID]["createdByUid"], created_by)
        self.assertEqual(firebase.db.writes[writes_before][3], {"claimsSyncStatus": "synced"})
        self.assertEqual(firebase.auth.users[UID].custom_claims, {"unrelated": "preserved", "admin": True, "superAdmin": True})

    def test_email_change_before_claim_write_stops_and_leaves_pending(self):
        firebase = FakeFirebase(claims={"other": "keep"}, change_email_on_get_call=2)
        with self.assertRaisesRegex(BootstrapError, "identity changed"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.store["adminMembers"][UID]["claimsSyncStatus"], "pending")
        self.assertEqual(firebase.auth.set_calls, [])

    def test_malformed_custom_claims_stop_and_leave_pending(self):
        firebase = FakeFirebase(claims=["unexpected", "list"])
        with self.assertRaisesRegex(BootstrapError, "malformed custom claims"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.store["adminMembers"][UID]["claimsSyncStatus"], "pending")
        self.assertEqual(firebase.auth.set_calls, [])

    def test_final_roster_update_failure_is_recoverable_without_duplicate(self):
        firebase = FakeFirebase(claims={"keep": True})
        firebase.db.fail_next_update = True
        with self.assertRaisesRegex(BootstrapError, "could not be finalized"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.store["adminMembers"][UID]["claimsSyncStatus"], "pending")
        self.assertEqual(firebase.auth.users[UID].custom_claims, {"keep": True, "admin": True, "superAdmin": True})
        self.assertEqual(run(firebase, apply=True), "recovered")
        self.assertEqual(len([w for w in firebase.db.writes if w[0] == "create"]), 1)
        self.assertEqual(firebase.db.store["adminMembers"][UID]["claimsSyncStatus"], "synced")

    def test_pending_dry_run_reports_recovery_without_writes(self):
        roster = {"uid": UID, "role": "super_admin", "status": "active", "claimsSyncStatus": "pending"}
        firebase = FakeFirebase(roster=roster)
        self.assertEqual(run(firebase), "recovery-pending")
        self.assertEqual(firebase.db.writes, [])
        self.assertEqual(firebase.auth.set_calls, [])

    def test_synced_is_noop(self):
        roster = {"uid": UID, "role": "super_admin", "status": "active", "claimsSyncStatus": "synced"}
        firebase = FakeFirebase(roster=roster)
        self.assertEqual(run(firebase, apply=True), "already-synced")
        self.assertEqual(firebase.db.writes, [])
        self.assertEqual(firebase.auth.set_calls, [])

    def test_invalid_existing_roster_is_never_repaired(self):
        for changes in ({"role": "admin"}, {"status": "inactive"}, {"uid": "different"}):
            roster = {"uid": UID, "role": "super_admin", "status": "active", "claimsSyncStatus": "pending", **changes}
            firebase = FakeFirebase(roster=roster)
            with self.subTest(changes=changes), self.assertRaises(BootstrapError):
                run(firebase, apply=True)
            self.assertEqual(firebase.db.writes, [])
            self.assertEqual(firebase.auth.set_calls, [])

    def test_second_super_admin_is_rejected(self):
        firebase = FakeFirebase(other_super_admin=True)
        with self.assertRaisesRegex(BootstrapError, "Another Super Admin"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.writes, [])

    def test_inactive_second_super_admin_is_also_rejected(self):
        firebase = FakeFirebase(other_super_admin=True, other_super_admin_status="inactive")
        with self.assertRaisesRegex(BootstrapError, "Another Super Admin"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.writes, [])

    def test_unknown_claims_sync_status_is_never_repaired(self):
        roster = {"uid": UID, "role": "super_admin", "status": "active", "claimsSyncStatus": "unknown"}
        firebase = FakeFirebase(roster=roster, claims={"keep": True})
        with self.assertRaisesRegex(BootstrapError, "unknown claimsSyncStatus"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.writes, [])
        self.assertEqual(firebase.auth.set_calls, [])

    def test_uid_must_match_super_admin_setting(self):
        firebase = FakeFirebase()
        with self.assertRaisesRegex(BootstrapError, "does not match configured SUPER_ADMIN_UID"):
            run_bootstrap(uid="other", expected_project_id=PROJECT, apply=True, confirm_email=EMAIL,
                          settings=settings(), firebase=firebase)
        self.assertEqual(firebase.db.writes, [])

    def test_missing_super_admin_setting_stops_before_firebase_access(self):
        firebase = FakeFirebase()
        with self.assertRaisesRegex(BootstrapError, "SUPER_ADMIN_UID is required"):
            run_bootstrap(uid=UID, expected_project_id=PROJECT, apply=True, confirm_email=EMAIL,
                          settings=settings(uid=""), firebase=firebase)
        self.assertEqual(firebase.db.reads, [])
        self.assertEqual(firebase.db.writes, [])

    def test_project_setting_and_initialized_project_must_match(self):
        firebase = FakeFirebase()
        with self.assertRaisesRegex(BootstrapError, "does not match configured"):
            run_bootstrap(uid=UID, expected_project_id="wrong", apply=False, confirm_email=None,
                          settings=settings(), firebase=firebase)
        wrong_app = FakeFirebase(project_id="wrong")
        with self.assertRaisesRegex(BootstrapError, "Initialized Firebase project"):
            run(wrong_app)
        self.assertEqual(wrong_app.db.reads, [])
        self.assertEqual(firebase.db.writes, [])
        self.assertEqual(wrong_app.db.writes, [])

    def test_wrong_email_confirmation_prevents_all_writes(self):
        firebase = FakeFirebase()
        with self.assertRaisesRegex(BootstrapError, "exactly match"):
            run(firebase, apply=True, confirm=False)
        self.assertEqual(firebase.db.writes, [])
        self.assertEqual(firebase.auth.set_calls, [])

    def test_wrong_uid_phrase_prevents_all_writes(self):
        firebase = FakeFirebase()
        with self.assertRaisesRegex(BootstrapError, "Confirmation did not match"):
            run_bootstrap(uid=UID, expected_project_id=PROJECT, apply=True, confirm_email=EMAIL,
                          settings=settings(), firebase=firebase,
                          input_fn=lambda _prompt: "BOOTSTRAP another-uid", output=lambda _message: None)
        self.assertEqual(firebase.db.writes, [])
        self.assertEqual(firebase.auth.set_calls, [])

    def test_missing_auth_user_stops_without_writes(self):
        firebase = FakeFirebase()
        firebase.auth.users.clear()
        with self.assertRaisesRegex(BootstrapError, "does not exist"):
            run(firebase, apply=True)
        self.assertEqual(firebase.db.writes, [])

    def test_none_claims_are_supported(self):
        firebase = FakeFirebase(claims=None)
        self.assertEqual(run(firebase, apply=True), "created")
        self.assertEqual(firebase.auth.users[UID].custom_claims, {"admin": True, "superAdmin": True})

    def test_only_admin_members_collection_is_touched(self):
        firebase = FakeFirebase()
        run(firebase, apply=True)
        touched = {entry[1] for entry in firebase.db.writes}
        self.assertEqual(touched, {"adminMembers"})
        self.assertNotIn("users", firebase.db.store)
        self.assertNotIn("adminAuditLogs", firebase.db.store)
        self.assertNotIn("devices", firebase.db.store)


if __name__ == "__main__":
    unittest.main()

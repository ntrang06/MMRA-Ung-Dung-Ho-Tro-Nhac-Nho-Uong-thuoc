import pytest
from fastapi.testclient import TestClient
from google.api_core.exceptions import GoogleAPICallError
from app.api.v1.endpoints import feedback, notifications, admin
from tests.test_admin_permissions import _setup_admin_test_env


def _store_db(store):
    class Snapshot:
        def __init__(self, doc_id, data):
            self.id = doc_id
            self.data = data
            self.exists = data is not None

        def to_dict(self):
            return dict(self.data) if self.data is not None else None

    class Reference:
        def __init__(self, collection, doc_id):
            self.collection_name = collection
            self.doc_id = doc_id
            self.id = doc_id

        def set(self, data):
            store.setdefault(self.collection_name, {})[self.doc_id] = dict(data)

        def get(self, *args, **kwargs):
            return Snapshot(self.doc_id, store.setdefault(self.collection_name, {}).get(self.doc_id))

        def update(self, data):
            store.setdefault(self.collection_name, {})[self.doc_id].update(data)

        def delete(self):
            store.setdefault(self.collection_name, {}).pop(self.doc_id, None)

        def collection(self, name):
            return Collection(f"{self.collection_name}/{self.doc_id}/{name}")

    class Collection:
        def __init__(self, name, filters=()):
            self.name = name
            self.filters = filters

        def document(self, doc_id):
            return Reference(self.name, doc_id)

        def where(self, field, operator, value):
            return Collection(self.name, self.filters + ((field, operator, value),))

        def stream(self):
            items = store.setdefault(self.name, {}).items()
            for doc_id, data in items:
                if all(data.get(field) == value for field, operator, value in self.filters):
                    yield Snapshot(doc_id, data)

    class DB:
        def collection(self, name):
            return Collection(name)

        def transaction(self):
            class Transaction:
                def create(self, reference, data):
                    if reference.get().exists:
                        raise AssertionError("fake transaction duplicate create")
                    reference.set(data)

                def update(self, reference, data):
                    reference.update(data)

                def delete(self, reference):
                    reference.delete()

            return Transaction()

    return DB()


def test_feedback_and_notification_routes_and_auth(monkeypatch):
    app, store, accessed_collections, _ = _setup_admin_test_env(monkeypatch)
    store["users"] = {"user-001": {}}
    store["users/user-001/devices"] = {
        "device-1": {"fcmToken": "fake-device-token", "notificationsEnabled": True},
    }
    db = _store_db(store)
    monkeypatch.setattr(feedback, "get_firestore_client", lambda: db)
    monkeypatch.setattr(notifications, "get_firestore_client", lambda: db)
    monkeypatch.setattr("app.api.v1.shared.get_firestore_client", lambda: db)
    class FakeSendResult:
        success_count = 1
        failure_count = 0
        responses = [type("Response", (), {"exception": None})()]
    sent_messages = []
    def fake_send_each(messages, app=None):
        sent_messages.extend(messages)
        return FakeSendResult()
    monkeypatch.setattr(notifications.messaging, "send_each", fake_send_each)

    with TestClient(app) as client:
        # 1. Client Feedback without auth -> 401
        resp = client.post("/api/v1/feedback", json={"type": "Báo lỗi", "content": "Thuốc bị lỗi"})
        assert resp.status_code == 401

        # 2. Client Feedback with auth -> 201
        headers_user = {"Authorization": "Bearer tok-user"}
        resp = client.post("/api/v1/feedback", headers=headers_user, json={"type": "Báo lỗi", "content": "Thuốc bị lỗi"})
        assert resp.status_code == 201
        data = resp.json()
        assert data["type"] == "Báo lỗi"
        assert data["content"] == "Thuốc bị lỗi"
        assert data["status"] == "Chờ xử lý"

        # 3. Admin Feedback List without admin role -> 403
        resp = client.get("/api/v1/admin/feedback", headers=headers_user)
        assert resp.status_code == 403

        # 4. Admin Feedback List with admin role -> 200
        headers_admin = {"Authorization": "Bearer tok-admin"}
        resp = client.get("/api/v1/admin/feedback", headers=headers_admin)
        assert resp.status_code == 200

        # 5. Client Notification List with auth -> 200
        resp = client.get("/api/v1/notifications", headers=headers_user)
        assert resp.status_code == 200

        # 6. Admin Notification Create with admin -> 201
        resp = client.post(
            "/api/v1/admin/notifications",
            headers=headers_admin,
            json={"title": "Bảo trì", "content": "Hệ thống bảo trì", "targetAudience": "Tất cả người dùng"},
        )
        assert resp.status_code == 201
        notif_data = resp.json()
        assert notif_data["title"] == "Bảo trì"
        assert notif_data["status"] == "draft"

        # 7. Admin Notification Send -> 200
        notif_id = notif_data["notificationId"]
        resp = client.post(f"/api/v1/admin/notifications/{notif_id}/send", headers=headers_admin)
        assert resp.status_code == 200, resp.text
        sent_data = resp.json()
        assert sent_data["status"] == "sent"


def test_feedback_firestore_write_failure_returns_service_error(monkeypatch):
    app, _, _, _ = _setup_admin_test_env(monkeypatch)
    monkeypatch.setattr(
        feedback,
        "get_firestore_client",
        lambda: (_ for _ in ()).throw(GoogleAPICallError("unavailable")),
    )

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/feedback",
            headers={"Authorization": "Bearer tok-user"},
            json={"type": "Bug", "content": "Cannot save"},
        )

    assert response.status_code == 503
    assert response.json()["detail"]["code"] == "feedback_unavailable"


def test_client_notification_firestore_read_failure_returns_service_error(monkeypatch):
    app, _, _, _ = _setup_admin_test_env(monkeypatch)
    monkeypatch.setattr(
        notifications,
        "get_firestore_client",
        lambda: (_ for _ in ()).throw(GoogleAPICallError("unavailable")),
    )

    with TestClient(app) as client:
        response = client.get(
            "/api/v1/notifications",
            headers={"Authorization": "Bearer tok-user"},
        )

    assert response.status_code == 503
    assert response.json()["detail"]["code"] == "notifications_unavailable"

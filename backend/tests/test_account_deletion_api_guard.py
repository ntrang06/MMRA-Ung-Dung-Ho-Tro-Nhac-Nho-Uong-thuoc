
from unittest.mock import Mock

import pytest
from fastapi.testclient import TestClient

from app.api.deps import CurrentUser, get_current_user
from app.api import write_guard
from app.api.v1.endpoints import medicines
from app.main import app


TEST_UID = "account-deletion-test-user"

MEDICINE_PAYLOAD = {
    "medicineName": "Test Medicine",
    "strength": "500",
    "strengthUnit": "mg",
    "dosageForm": "tablet",
    "note": "Security test only",
    "imageUrl": None,
}


def mock_deletion_status(
    monkeypatch,
    status,
):
    snapshot = Mock()
    snapshot.exists = True
    snapshot.to_dict.return_value = {
        "uid": TEST_UID,
        "status": status,
    }

    reference = Mock()
    reference.get.return_value = snapshot

    monkeypatch.setattr(
        write_guard,
        "get_deletion_status_reference",
        lambda uid: reference,
    )

    return reference


@pytest.fixture
def authenticated_client():
    app.dependency_overrides[get_current_user] = (
        lambda: CurrentUser(uid=TEST_UID)
    )

    try:
        with TestClient(app) as client:
            yield client
    finally:
        app.dependency_overrides.pop(
            get_current_user,
            None,
        )


@pytest.mark.parametrize(
    "status",
    [
        "confirmed",
        "processing",
        "failed",
        "completed",
    ],
)
def test_confirmed_deletion_blocks_medicine_create(
    monkeypatch,
    authenticated_client,
    status,
):
    reference = mock_deletion_status(
        monkeypatch,
        status,
    )

    def forbidden_write(*args, **kwargs):
        pytest.fail(
            "Firestore write attempted for blocked account"
        )

    monkeypatch.setattr(
        medicines,
        "user_collection",
        forbidden_write,
    )

    monkeypatch.setattr(
        medicines,
        "user_document",
        forbidden_write,
    )

    response = authenticated_client.post(
        "/api/v1/medicines",
        headers={
            "Idempotency-Key": (
                "account-deletion-security-test"
            ),
        },
        json=MEDICINE_PAYLOAD,
    )

    assert response.status_code == 409

    body = response.json()

    assert body["detail"]["code"] == (
        "account_deletion_in_progress"
    )

    reference.get.assert_called_once()


def test_unavailable_deletion_state_blocks_medicine(
    monkeypatch,
    authenticated_client,
):
    def unavailable(uid):
        raise RuntimeError(
            "Firestore temporarily unavailable"
        )

    monkeypatch.setattr(
        write_guard,
        "get_deletion_status_reference",
        unavailable,
    )

    def forbidden_write(*args, **kwargs):
        pytest.fail(
            "Firestore write attempted while state unavailable"
        )

    monkeypatch.setattr(
        medicines,
        "user_collection",
        forbidden_write,
    )

    monkeypatch.setattr(
        medicines,
        "user_document",
        forbidden_write,
    )

    response = authenticated_client.post(
        "/api/v1/medicines",
        headers={
            "Idempotency-Key": (
                "account-deletion-unavailable-test"
            ),
        },
        json=MEDICINE_PAYLOAD,
    )

    assert response.status_code == 503

    assert response.json()["detail"]["code"] == (
        "account_state_unavailable"
    )

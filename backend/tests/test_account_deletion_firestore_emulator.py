
import os
import socket
from uuid import uuid4

import pytest
from google.auth.credentials import AnonymousCredentials
from google.cloud import firestore

from app.services.account_deletion_lease import (
    DeletionLeaseBusy,
    acquire_deletion_lease,
    get_deletion_lease_status,
    release_deletion_lease,
)
from app.services.account_deletion_progress_store import (
    save_completed_step,
)


PROJECT_ID = "demo-mmra-deletion"
EMULATOR_HOST = "127.0.0.1:8080"


@pytest.fixture
def emulator_account(monkeypatch):
    """
    Integration test against LOCAL Firestore Emulator.

    Does not:
    - Use Firebase production credentials
    - Delete real user accounts
    - Modify PostgreSQL
    - Delete Firebase Authentication
    """

    if os.getenv(
        "MMRA_RUN_FIRESTORE_EMULATOR_TESTS"
    ) != "1":
        pytest.skip(
            "Firestore Emulator integration disabled."
        )

    if os.getenv(
        "FIRESTORE_EMULATOR_HOST"
    ) != EMULATOR_HOST:
        pytest.fail(
            "Expected local Firestore Emulator only."
        )

    if os.getenv(
        "GCLOUD_PROJECT"
    ) != PROJECT_ID:
        pytest.fail(
            "Expected isolated demo project."
        )

    try:
        with socket.create_connection(
            ("127.0.0.1", 8080),
            timeout=2,
        ):
            pass
    except OSError:
        pytest.fail(
            "Firestore Emulator is not running."
        )

    client = firestore.Client(
        project=PROJECT_ID,
        credentials=AnonymousCredentials(),
    )

    uid = "emulator-test-" + uuid4().hex

    reference = (
        client.collection("accountDeletionRequests")
        .document(uid)
    )

    reference.set({
        "uid": uid,
        "status": "confirmed",
        "workflowStatus": "confirmed",
        "completedSteps": [],
        "leaseToken": None,
        "leaseExpiresAt": None,
    })

    try:
        yield client, uid, reference
    finally:
        reference.delete()
        client.close()


def test_only_one_worker_can_acquire(
    emulator_account,
):
    client, uid, reference = emulator_account

    first_lease = acquire_deletion_lease(
        uid,
        client=client,
    )

    with pytest.raises(DeletionLeaseBusy):
        acquire_deletion_lease(
            uid,
            client=client,
        )

    snapshot = reference.get()
    data = snapshot.to_dict()

    assert data["leaseToken"] == (
        first_lease.token
    )

    assert release_deletion_lease(
        first_lease,
        client=client,
    ) is True


def test_first_step_saved_to_firestore(
    emulator_account,
):
    client, uid, reference = emulator_account

    lease = acquire_deletion_lease(
        uid,
        client=client,
    )

    progress = save_completed_step(
        lease,
        "lock_writes",
        client=client,
    )

    assert progress.status == "processing"

    assert progress.completed_steps == (
        "lock_writes",
    )

    saved = reference.get().to_dict()

    assert saved["status"] == "processing"

    assert saved["workflowStatus"] == (
        "processing"
    )

    assert saved["completedSteps"] == [
        "lock_writes"
    ]

    status = get_deletion_lease_status(
        uid,
        client=client,
    )

    assert status["nextStep"] == (
        "delete_user_documents"
    )

    assert release_deletion_lease(
        lease,
        client=client,
    ) is True


def test_worker_can_resume_after_release(
    emulator_account,
):
    client, uid, reference = emulator_account

    first_lease = acquire_deletion_lease(
        uid,
        client=client,
    )

    save_completed_step(
        first_lease,
        "lock_writes",
        client=client,
    )

    assert release_deletion_lease(
        first_lease,
        client=client,
    ) is True

    second_lease = acquire_deletion_lease(
        uid,
        client=client,
    )

    assert second_lease.token != (
        first_lease.token
    )

    assert second_lease.progress.status == (
        "processing"
    )

    assert second_lease.progress.completed_steps == (
        "lock_writes",
    )

    assert release_deletion_lease(
        second_lease,
        client=client,
    ) is True

    saved = reference.get().to_dict()

    assert saved["completedSteps"] == [
        "lock_writes"
    ]

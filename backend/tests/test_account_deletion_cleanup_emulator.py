
import os
import socket
from uuid import uuid4

import pytest
from google.auth.credentials import AnonymousCredentials
from google.cloud import firestore

from app.services.account_deletion_cleanup import (
    delete_family_invitations,
    delete_family_links,
    delete_user_documents,
)


PROJECT_ID = "demo-mmra-deletion"
EMULATOR_HOST = "127.0.0.1:8080"


@pytest.fixture
def sample_accounts():
    """
    Only run against the local Firestore Emulator.

    All test data uses random test identifiers.
    No Firebase Auth or PostgreSQL operations.
    """

    if os.getenv(
        "MMRA_RUN_FIRESTORE_EMULATOR_TESTS"
    ) != "1":
        pytest.skip("Emulator tests are disabled.")

    if os.getenv(
        "FIRESTORE_EMULATOR_HOST"
    ) != EMULATOR_HOST:
        pytest.fail(
            "Refusing to run outside local emulator."
        )

    if os.getenv("GCLOUD_PROJECT") != PROJECT_ID:
        pytest.fail("Unexpected Firebase project.")

    try:
        with socket.create_connection(
            ("127.0.0.1", 8080),
            timeout=2,
        ):
            pass
    except OSError:
        pytest.fail("Firestore Emulator is not running.")

    client = firestore.Client(
        project=PROJECT_ID,
        credentials=AnonymousCredentials(),
    )

    suffix = uuid4().hex

    uid_a = f"test-account-a-{suffix}"
    uid_b = f"test-account-b-{suffix}"

    user_a = client.collection(
        "users"
    ).document(uid_a)

    user_b = client.collection(
        "users"
    ).document(uid_b)

    medicine_a = user_a.collection(
        "medicines"
    ).document("medicine-001")

    dose_a = medicine_a.collection(
        "doses"
    ).document("dose-001")

    schedule_a = user_a.collection(
        "schedules"
    ).document("schedule-001")

    medicine_b = user_b.collection(
        "medicines"
    ).document("medicine-002")

    shared_link = client.collection(
        "familyLinks"
    ).document(f"shared-{suffix}")

    unrelated_link = client.collection(
        "familyLinks"
    ).document(f"unrelated-{suffix}")

    shared_invite = client.collection(
        "familyInvitations"
    ).document(f"invite-a-{suffix}")

    unrelated_invite = client.collection(
        "familyInvitations"
    ).document(f"invite-b-{suffix}")

    references = [
        user_a,
        user_b,
        medicine_a,
        dose_a,
        schedule_a,
        medicine_b,
        shared_link,
        unrelated_link,
        shared_invite,
        unrelated_invite,
    ]

    user_a.set({
        "displayName": "Test Account A",
    })

    user_b.set({
        "displayName": "Test Account B",
    })

    medicine_a.set({
        "medicineName": "Medicine A",
    })

    dose_a.set({
        "status": "pending",
    })

    schedule_a.set({
        "time": "08:00",
    })

    medicine_b.set({
        "medicineName": "Medicine B",
    })

    shared_link.set({
        "ownerUid": uid_a,
        "caregiverUid": uid_b,
    })

    unrelated_link.set({
        "ownerUid": uid_b,
        "caregiverUid": "other-test-user",
    })

    shared_invite.set({
        "ownerUid": uid_a,
        "acceptedByUid": uid_b,
    })

    unrelated_invite.set({
        "ownerUid": uid_b,
        "acceptedByUid": "other-test-user",
    })

    try:
        yield {
            "client": client,
            "uid_a": uid_a,
            "uid_b": uid_b,
            "user_a": user_a,
            "user_b": user_b,
            "medicine_a": medicine_a,
            "dose_a": dose_a,
            "schedule_a": schedule_a,
            "medicine_b": medicine_b,
            "shared_link": shared_link,
            "unrelated_link": unrelated_link,
            "shared_invite": shared_invite,
            "unrelated_invite": unrelated_invite,
        }

    finally:
        # Remove test records only.
        # Children first, then parents.
        for reference in reversed(references):
            reference.delete()

        client.close()


def test_delete_only_target_account(
    sample_accounts,
):
    data = sample_accounts

    client = data["client"]
    uid_a = data["uid_a"]

    deleted = delete_user_documents(
        uid_a,
        client,
    )

    assert deleted == 4

    assert not data["user_a"].get().exists
    assert not data["medicine_a"].get().exists
    assert not data["dose_a"].get().exists
    assert not data["schedule_a"].get().exists

    # The other account must remain untouched.
    assert data["user_b"].get().exists
    assert data["medicine_b"].get().exists

    assert (
        data["medicine_b"]
        .get()
        .to_dict()["medicineName"]
        == "Medicine B"
    )


def test_delete_only_related_family_records(
    sample_accounts,
):
    data = sample_accounts

    client = data["client"]
    uid_a = data["uid_a"]

    deleted_links = delete_family_links(
        uid_a,
        client,
    )

    deleted_invites = delete_family_invitations(
        uid_a,
        client,
    )

    assert deleted_links == 1
    assert deleted_invites == 1

    assert not data["shared_link"].get().exists
    assert not data["shared_invite"].get().exists

    # Unrelated Family records remain.
    assert data["unrelated_link"].get().exists
    assert data["unrelated_invite"].get().exists

    # Account B is never deleted.
    assert data["user_b"].get().exists


def test_cleanup_can_be_retried_safely(
    sample_accounts,
):
    data = sample_accounts

    client = data["client"]
    uid_a = data["uid_a"]

    first_delete = delete_user_documents(
        uid_a,
        client,
    )

    second_delete = delete_user_documents(
        uid_a,
        client,
    )

    assert first_delete == 4
    assert second_delete == 0

    first_links = delete_family_links(
        uid_a,
        client,
    )

    second_links = delete_family_links(
        uid_a,
        client,
    )

    assert first_links == 1
    assert second_links == 0

    first_invites = delete_family_invitations(
        uid_a,
        client,
    )

    second_invites = delete_family_invitations(
        uid_a,
        client,
    )

    assert first_invites == 1
    assert second_invites == 0

    assert data["user_b"].get().exists
    assert data["medicine_b"].get().exists
    assert data["unrelated_link"].get().exists
    assert data["unrelated_invite"].get().exists

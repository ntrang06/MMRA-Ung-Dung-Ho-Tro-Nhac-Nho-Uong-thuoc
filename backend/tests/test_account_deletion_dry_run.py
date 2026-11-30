
import pytest

from app.services.account_deletion_dry_run import (
    DeletionDryRunError,
    simulate_deletion_workflow,
)
from app.services.account_deletion_inventory import (
    AccountDeletionInventory,
)
from app.services.account_deletion_workflow import (
    DELETION_STEPS,
)


UID = "test-user-001"


def inventory(
    documents=0,
):
    return AccountDeletionInventory(
        user_documents=documents,
        family_links=0,
        family_invitations=0,
        password_reset_records=0,
    )


def request(
    status="confirmed",
    steps=(),
):
    return {
        "uid": UID,
        "status": status,
        "workflowStatus": status,
        "completedSteps": list(steps),
    }


def test_complete_dry_run():
    original = request()

    result = simulate_deletion_workflow(
        UID,
        original,
        inventory(),
    )

    assert result.final_status == "completed"
    assert result.simulated_steps == DELETION_STEPS
    assert result.remaining_steps == ()
    assert result.data_deleted is False
    assert result.progress_saved is False

    assert original["status"] == "confirmed"
    assert original["completedSteps"] == []


def test_interruption_before_cleanup():
    result = simulate_deletion_workflow(
        UID,
        request(),
        inventory(),
        fail_before_step="delete_user_documents",
    )

    assert result.interrupted is True
    assert result.simulated_steps == (
        "lock_writes",
    )
    assert result.remaining_steps[0] == (
        "delete_user_documents"
    )


def test_resume_from_saved_progress():
    result = simulate_deletion_workflow(
        UID,
        request(
            status="processing",
            steps=("lock_writes",),
        ),
        inventory(),
    )

    assert result.simulated_steps[0] == (
        "delete_user_documents"
    )
    assert result.final_status == "completed"


def test_cannot_delete_auth_with_remaining_data():
    with pytest.raises(DeletionDryRunError):
        simulate_deletion_workflow(
            UID,
            request(),
            inventory(documents=12),
        )


def test_invalid_interruption_step():
    with pytest.raises(DeletionDryRunError):
        simulate_deletion_workflow(
            UID,
            request(),
            inventory(),
            fail_before_step="unknown_step",
        )


def test_wrong_uid_is_rejected():
    with pytest.raises(ValueError):
        simulate_deletion_workflow(
            "another-user",
            request(),
            inventory(),
        )


def test_completed_has_no_remaining_steps():
    result = simulate_deletion_workflow(
        UID,
        request(
            status="completed",
            steps=DELETION_STEPS,
        ),
        inventory(),
    )

    assert result.simulated_steps == ()
    assert result.remaining_steps == ()
    assert result.final_status == "completed"

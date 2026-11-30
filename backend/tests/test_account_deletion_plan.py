
import pytest

from app.services.account_deletion_inventory import (
    AccountDeletionInventory,
)
from app.services.account_deletion_plan import (
    DeletionPlanError,
    build_deletion_plan,
)
from app.services.account_deletion_workflow import (
    DELETION_STEPS,
)


UID = "test-user-001"


def make_inventory(
    user_documents=0,
    family_links=0,
    family_invitations=0,
    password_reset_records=0,
):
    return AccountDeletionInventory(
        user_documents=user_documents,
        family_links=family_links,
        family_invitations=family_invitations,
        password_reset_records=password_reset_records,
    )


def make_request(
    status="confirmed",
    steps=(),
):
    return {
        "uid": UID,
        "status": status,
        "workflowStatus": status,
        "completedSteps": list(steps),
    }


def test_confirmed_account_starts_with_lock():
    plan = build_deletion_plan(
        UID,
        make_request(),
        make_inventory(user_documents=12),
    )

    assert plan.status == "confirmed"
    assert plan.next_step == "lock_writes"
    assert plan.remaining_documents == 12
    assert plan.remaining_steps == DELETION_STEPS
    assert plan.can_delete_auth is False
    assert plan.dry_run is True


def test_processing_resumes_correct_step():
    plan = build_deletion_plan(
        UID,
        make_request(
            status="processing",
            steps=("lock_writes",),
        ),
        make_inventory(user_documents=5),
    )

    assert plan.next_step == "delete_user_documents"
    assert plan.remaining_steps == DELETION_STEPS[1:]


def test_auth_delete_blocked_when_data_remains():
    steps = DELETION_STEPS[:-1]

    with pytest.raises(DeletionPlanError):
        build_deletion_plan(
            UID,
            make_request(
                status="processing",
                steps=steps,
            ),
            make_inventory(user_documents=1),
        )


def test_auth_delete_allowed_only_after_cleanup():
    steps = DELETION_STEPS[:-1]

    plan = build_deletion_plan(
        UID,
        make_request(
            status="processing",
            steps=steps,
        ),
        make_inventory(),
    )

    assert plan.next_step == "delete_firebase_auth"
    assert plan.can_delete_auth is True
    assert plan.remaining_documents == 0

    # This is only a planning result.
    assert plan.dry_run is True


def test_wrong_uid_is_rejected():
    data = make_request()
    data["uid"] = "another-user"

    with pytest.raises(DeletionPlanError):
        build_deletion_plan(
            UID,
            data,
            make_inventory(),
        )


@pytest.mark.parametrize(
    "invalid_count",
    [-1, True, 1.5, None],
)
def test_invalid_inventory_is_rejected(
    invalid_count,
):
    inventory = make_inventory(
        user_documents=invalid_count,
    )

    with pytest.raises(DeletionPlanError):
        build_deletion_plan(
            UID,
            make_request(),
            inventory,
        )


def test_completed_workflow_has_no_more_steps():
    plan = build_deletion_plan(
        UID,
        make_request(
            status="completed",
            steps=DELETION_STEPS,
        ),
        make_inventory(),
    )

    assert plan.next_step is None
    assert plan.remaining_steps == ()
    assert plan.can_delete_auth is False


def test_inconsistent_progress_is_rejected():
    with pytest.raises(DeletionPlanError):
        build_deletion_plan(
            UID,
            make_request(
                status="processing",
                steps=(),
            ),
            make_inventory(),
        )

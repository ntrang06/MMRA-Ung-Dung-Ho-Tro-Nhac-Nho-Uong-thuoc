
from dataclasses import dataclass

from app.services.account_deletion_consistency import (
    DeletionConsistencyError,
    validate_deletion_consistency,
)
from app.services.account_deletion_inventory import (
    AccountDeletionInventory,
)
from app.services.account_deletion_workflow import (
    DELETION_STEPS,
)


class DeletionPlanError(ValueError):
    pass


@dataclass(frozen=True)
class DeletionPlan:
    uid: str
    status: str
    next_step: str | None
    remaining_steps: tuple[str, ...]
    remaining_documents: int
    can_delete_auth: bool
    dry_run: bool = True


def build_deletion_plan(
    uid: str,
    request_data: dict,
    inventory: AccountDeletionInventory,
) -> DeletionPlan:
    """
    Build a read-only deletion plan.

    No data is deleted.
    No workflow progress is saved.
    No Firebase Auth account is modified.
    """

    try:
        state = validate_deletion_consistency(
            request_data,
            expected_uid=uid,
        )
    except DeletionConsistencyError as error:
        raise DeletionPlanError(
            "Invalid deletion request state."
        ) from error

    counts = (
        inventory.user_documents,
        inventory.family_links,
        inventory.family_invitations,
        inventory.password_reset_records,
    )

    if any(
        type(value) is not int or value < 0
        for value in counts
    ):
        raise DeletionPlanError(
            "Invalid deletion inventory."
        )

    remaining_documents = sum(counts)

    completed_steps = state.progress.completed_steps

    remaining_steps = DELETION_STEPS[
        len(completed_steps):
    ]

    next_step = state.next_step

    if state.is_complete:
        remaining_steps = ()
        next_step = None

    can_delete_auth = (
        not state.is_complete
        and next_step == "delete_firebase_auth"
        and remaining_documents == 0
    )

    if (
        next_step == "delete_firebase_auth"
        and remaining_documents != 0
    ):
        raise DeletionPlanError(
            "Account data remains. "
            "Firebase Auth deletion is forbidden."
        )

    return DeletionPlan(
        uid=uid,
        status=state.status,
        next_step=next_step,
        remaining_steps=remaining_steps,
        remaining_documents=remaining_documents,
        can_delete_auth=can_delete_auth,
    )

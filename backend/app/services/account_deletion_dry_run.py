
from dataclasses import dataclass

from app.services.account_deletion_inventory import (
    AccountDeletionInventory,
)
from app.services.account_deletion_plan import (
    build_deletion_plan,
)
from app.services.account_deletion_workflow import (
    DELETION_STEPS,
    from_firestore_data,
    mark_step_completed,
    next_step,
)


class DeletionDryRunError(RuntimeError):
    pass


@dataclass(frozen=True)
class DryRunResult:
    uid: str
    initial_status: str
    final_status: str
    simulated_steps: tuple[str, ...]
    remaining_steps: tuple[str, ...]
    interrupted: bool
    data_deleted: bool = False
    progress_saved: bool = False


def simulate_deletion_workflow(
    uid: str,
    request_data: dict,
    inventory: AccountDeletionInventory,
    *,
    fail_before_step: str | None = None,
) -> DryRunResult:
    """
    Simulate account deletion entirely in memory.

    Does not:
    - Delete Firestore documents
    - Delete PostgreSQL records
    - Delete Firebase Auth accounts
    - Save workflow progress
    - Acquire or modify a lease

    Inventory represents a fixed snapshot.
    This function does not perform fresh
    verification of actual backend data.
    """

    plan = build_deletion_plan(
        uid,
        request_data,
        inventory,
    )

    if (
        fail_before_step is not None
        and fail_before_step not in DELETION_STEPS
    ):
        raise DeletionDryRunError(
            "Unknown interruption step."
        )

    progress = from_firestore_data(
        request_data,
        uid,
    )

    simulated = []
    interrupted = False

    for step in plan.remaining_steps:

        if step == fail_before_step:
            interrupted = True
            break

        expected_step = next_step(progress)

        if step != expected_step:
            raise DeletionDryRunError(
                "Invalid deletion step order."
            )

        if step == "delete_firebase_auth":

            previous_steps_completed = (
                progress.completed_steps
                == DELETION_STEPS[:-1]
            )

            no_remaining_data = (
                plan.remaining_documents == 0
            )

            if (
                not previous_steps_completed
                or not no_remaining_data
            ):
                raise DeletionDryRunError(
                    "Firebase Auth deletion "
                    "is not allowed."
                )

        progress = mark_step_completed(
            progress,
            step,
        )

        simulated.append(step)

    remaining = DELETION_STEPS[
        len(progress.completed_steps):
    ]

    return DryRunResult(
        uid=uid,
        initial_status=plan.status,
        final_status=progress.status,
        simulated_steps=tuple(simulated),
        remaining_steps=remaining,
        interrupted=interrupted,
        data_deleted=False,
        progress_saved=False,
    )

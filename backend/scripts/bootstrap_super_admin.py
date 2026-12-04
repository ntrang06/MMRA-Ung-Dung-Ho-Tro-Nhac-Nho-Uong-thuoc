"""Explicit, operator-run Super Admin bootstrap with safe pending-claims recovery."""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Callable


ROSTER_COLLECTION = "adminMembers"
ADMIN_CLAIM = "admin"
SUPER_ADMIN_CLAIM = "superAdmin"


class BootstrapError(RuntimeError):
    """A safe, user-facing bootstrap validation or operation error."""


@dataclass(frozen=True)
class BootstrapSettings:
    firebase_project_id: str
    firebase_credentials_path: str | None
    super_admin_uid: str


def load_settings() -> BootstrapSettings:
    """Load only the Firebase settings needed here using backend .env conventions.

    This intentionally avoids the full application Settings model, whose unrelated
    OTP secrets and database/SMTP configuration are not needed for bootstrap.
    """
    try:
        from pydantic_settings import BaseSettings, SettingsConfigDict

        class _Settings(BaseSettings):
            model_config = SettingsConfigDict(
                env_file=".env",
                env_file_encoding="utf-8",
                extra="ignore",
                case_sensitive=False,
            )

            firebase_project_id: str
            firebase_credentials_path: str | None = None
            super_admin_uid: str

        settings = _Settings()
    except Exception as error:
        # Do not echo validation details because they can include environment values.
        raise BootstrapError(
            "Required bootstrap configuration is missing or invalid. Configure "
            "FIREBASE_PROJECT_ID and SUPER_ADMIN_UID in the environment or backend .env."
        ) from None

    project_id = settings.firebase_project_id.strip()
    super_admin_uid = settings.super_admin_uid.strip()
    if not project_id or not super_admin_uid:
        raise BootstrapError(
            "FIREBASE_PROJECT_ID and SUPER_ADMIN_UID must both be non-empty."
        )
    return BootstrapSettings(
        firebase_project_id=project_id,
        firebase_credentials_path=(settings.firebase_credentials_path or "").strip() or None,
        super_admin_uid=super_admin_uid,
    )


def _confirm_email_and_phrase(
    *, uid: str, email: str | None, confirm_email: str | None,
    input_fn: Callable[[str], str], output: Callable[[str], None],
) -> None:
    if not email or confirm_email != email:
        raise BootstrapError("--confirm-email must exactly match the Firebase Auth email.")
    phrase = f"BOOTSTRAP {uid}"
    if input_fn(f"Type {phrase} to proceed: ") != phrase:
        raise BootstrapError("Confirmation did not match; no changes were made.")


def _safe_claim_summary(claims: Any) -> str:
    values = claims if isinstance(claims, dict) else {}
    # Do not print arbitrary custom claims; display only the two management flags.
    return f"admin={values.get(ADMIN_CLAIM)!r}, superAdmin={values.get(SUPER_ADMIN_CLAIM)!r}"


def run_bootstrap(
    *, uid: str, expected_project_id: str, apply: bool, confirm_email: str | None,
    settings: BootstrapSettings, firebase: Any,
    input_fn: Callable[[str], str] = input,
    output: Callable[[str], None] = print,
) -> str:
    """Run against an injected Firebase SDK (real SDK in CLI, fakes in tests)."""
    uid = uid.strip()
    if not uid or "/" in uid:
        raise BootstrapError("A valid Firebase UID is required.")
    if expected_project_id != settings.firebase_project_id:
        raise BootstrapError("--expected-project-id does not match configured FIREBASE_PROJECT_ID.")
    if not settings.super_admin_uid:
        raise BootstrapError("SUPER_ADMIN_UID is required; refusing to infer a privileged UID.")
    if uid != settings.super_admin_uid:
        raise BootstrapError("--uid does not match configured SUPER_ADMIN_UID.")

    try:
        app = _initialize_app(firebase, settings)
    except Exception:
        raise BootstrapError("Could not initialize Firebase with the configured project credentials.") from None
    if getattr(app, "project_id", None) != expected_project_id:
        raise BootstrapError("Initialized Firebase project does not match --expected-project-id.")

    try:
        user = firebase.auth.get_user(uid, app=app)
    except Exception as error:
        if _is_user_not_found(firebase.auth, error):
            raise BootstrapError("The specified Firebase Authentication user does not exist.") from None
        raise BootstrapError("Could not verify the Firebase Authentication user.") from None
    if getattr(user, "uid", None) != uid:
        raise BootstrapError("Firebase Authentication returned a different UID.")

    try:
        db = firebase.firestore.client(app=app)
        collection = db.collection(ROSTER_COLLECTION)
        ref = collection.document(uid)
        snapshot = ref.get()
        roster = snapshot.to_dict() if snapshot.exists else None
        other_super_admins = [
            doc.id for doc in collection.stream()
            if doc.id != uid and (doc.to_dict() or {}).get("role") == "super_admin"
        ]
    except Exception:
        raise BootstrapError("Could not inspect the Admin roster; no changes were made.") from None

    if other_super_admins:
        raise BootstrapError("Another Super Admin roster entry exists; review it manually.")

    recovery = False
    if roster is not None:
        if (
            roster.get("uid") != uid
            or roster.get("role") != "super_admin"
            or roster.get("status") != "active"
        ):
            raise BootstrapError(
                "Existing roster entry has an unexpected UID, role, or status; refusing to repair it."
            )
        sync_status = roster.get("claimsSyncStatus")
        if sync_status == "synced":
            output(f"Already bootstrapped for UID {uid}; no writes are needed.")
            return "already-synced"
        if sync_status != "pending":
            raise BootstrapError("Existing roster entry has an unknown claimsSyncStatus; review it manually.")
        recovery = True

    claims = getattr(user, "custom_claims", None)
    output(f"Project: {app.project_id}")
    output(f"UID: {uid}")
    output(f"Email: {getattr(user, 'email', None)}")
    output(f"Display name: {getattr(user, 'display_name', None)}")
    output(f"Management claims: {_safe_claim_summary(claims)}")
    output(f"Roster: {'pending recovery' if recovery else 'not present'}")

    if not apply:
        output("DRY RUN: no Firebase data changed.")
        return "recovery-pending" if recovery else "would-create"

    _confirm_email_and_phrase(
        uid=uid,
        email=getattr(user, "email", None),
        confirm_email=confirm_email,
        input_fn=input_fn,
        output=output,
    )

    if not recovery:
        from datetime import datetime, timezone

        now = datetime.now(timezone.utc)
        record = {
            "uid": uid,
            "email": user.email,
            "displayName": getattr(user, "display_name", None),
            "role": "super_admin",
            "status": "active",
            "createdAt": now,
            "createdByUid": uid,
            "updatedAt": now,
            "updatedByUid": uid,
            "claimsSyncStatus": "pending",
        }
        try:
            ref.create(record)
        except Exception as error:
            if _is_already_exists(firebase, error):
                raise BootstrapError(
                    "Roster changed during bootstrap; no claim changes were made. Re-run dry-run and review."
                ) from None
            raise BootstrapError("Could not create the pending roster entry.") from None

    # Re-check before the external claims write in case an operator changed the roster.
    try:
        current_snapshot = ref.get()
        current_roster = current_snapshot.to_dict() if current_snapshot.exists else None
    except Exception:
        raise BootstrapError("Could not re-check the pending roster entry; no claim changes were made.") from None
    if (
        not current_roster
        or current_roster.get("uid") != uid
        or current_roster.get("role") != "super_admin"
        or current_roster.get("status") != "active"
        or current_roster.get("claimsSyncStatus") != "pending"
    ):
        raise BootstrapError("Roster changed before claims sync; review it manually. No claims were changed.")

    # Re-read claims immediately before changing them so unrelated claims are preserved.
    try:
        latest_user = firebase.auth.get_user(uid, app=app)
        if getattr(latest_user, "uid", None) != uid or getattr(latest_user, "email", None) != user.email:
            raise BootstrapError("Firebase Auth identity changed during bootstrap; roster remains pending.")
        current_claims = getattr(latest_user, "custom_claims", None)
        if current_claims is None:
            merged_claims: dict[str, Any] = {}
        elif isinstance(current_claims, dict):
            merged_claims = dict(current_claims)
        else:
            raise BootstrapError("Firebase returned malformed custom claims; roster remains pending.")
        merged_claims[ADMIN_CLAIM] = True
        merged_claims[SUPER_ADMIN_CLAIM] = True
        firebase.auth.set_custom_user_claims(uid, merged_claims, app=app)
    except BootstrapError:
        raise
    except Exception:
        raise BootstrapError(
            "Custom Claims sync failed. The roster remains pending; re-run with --apply to recover."
        ) from None

    try:
        # On recovery, change only this field: preserve created/updated metadata.
        ref.update({"claimsSyncStatus": "synced"})
    except Exception:
        raise BootstrapError(
            "Claims were written but roster sync status could not be finalized. "
            "The pending entry is safe to recover by re-running with --apply."
        ) from None

    output("Bootstrap completed; roster claimsSyncStatus is synced.")
    return "recovered" if recovery else "created"


def _initialize_app(firebase: Any, settings: BootstrapSettings) -> Any:
    try:
        return firebase.get_app()
    except ValueError:
        pass
    credential_path = settings.firebase_credentials_path
    if credential_path:
        path = Path(credential_path)
        if not path.is_absolute():
            path = Path.cwd() / path
        credential = firebase.credentials.Certificate(str(path))
    else:
        credential = firebase.credentials.ApplicationDefault()
    try:
        return firebase.initialize_app(credential, options={"projectId": settings.firebase_project_id})
    except ValueError:
        return firebase.get_app()


def _is_user_not_found(auth_module: Any, error: Exception) -> bool:
    error_type = getattr(auth_module, "UserNotFoundError", None)
    return error_type is not None and isinstance(error, error_type)


def _is_already_exists(firebase: Any, error: Exception) -> bool:
    error_type = getattr(firebase, "AlreadyExistsError", None)
    if error_type is not None and isinstance(error, error_type):
        return True
    # Google Firestore exposes AlreadyExists from google.api_core.
    try:
        from google.api_core.exceptions import AlreadyExists
        return isinstance(error, AlreadyExists)
    except ImportError:
        return False


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--uid", required=True, help="Exact, owner-approved Firebase Authentication UID")
    parser.add_argument("--expected-project-id", required=True, help="Must match configured Firebase project ID")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--dry-run", action="store_true", help="Read and report only")
    mode.add_argument("--apply", action="store_true", help="Write after exact email and UID phrase confirmations")
    parser.add_argument("--confirm-email", help="Exact Firebase Auth email; required with --apply")
    args = parser.parse_args(argv)
    try:
        settings = load_settings()
        import firebase_admin
        from firebase_admin import auth, credentials, firestore

        firebase = type("FirebaseFacade", (), {
            "get_app": staticmethod(firebase_admin.get_app),
            "initialize_app": staticmethod(firebase_admin.initialize_app),
            "auth": auth,
            "credentials": credentials,
            "firestore": firestore,
        })
        run_bootstrap(
            uid=args.uid,
            expected_project_id=args.expected_project_id,
            apply=args.apply,
            confirm_email=args.confirm_email,
            settings=settings,
            firebase=firebase,
        )
        return 0
    except BootstrapError as error:
        parser.error(str(error))
    return 2


if __name__ == "__main__":
    raise SystemExit(main())

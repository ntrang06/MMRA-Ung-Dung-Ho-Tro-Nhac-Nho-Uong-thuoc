"""Safe startup checks for the local MMRA Backend."""

from __future__ import annotations

from sqlalchemy import create_engine, text
from sqlalchemy.engine import make_url

from app.core.config import Settings, get_settings


EXPECTED_PROJECT_ID = "mmra-dev"
EXPECTED_SUPER_ADMIN_UID = "fkplxmjVZohr36y9uaYGOZuWzTx2"
LOCAL_DATABASE_HOSTS = {"127.0.0.1", "localhost", "::1"}
PLACEHOLDER_MARKERS = ("CHANGE_ME", "REPLACE_", "YOUR-", "YOUR_")


def _db_failure_category(error: Exception) -> str:
    cause = getattr(error, "orig", None)
    message = str(cause or error).lower()
    if "password authentication failed" in message:
        return "database_password_rejected"
    if "database" in message and "does not exist" in message:
        return "database_missing"
    if "role" in message and "does not exist" in message:
        return "database_role_missing"
    if "connection refused" in message or "timed out" in message:
        return "database_unreachable"
    return type(error).__name__


def run_preflight(
    settings: Settings,
    *,
    engine_factory=create_engine,
    emit=print,
) -> int:
    if settings.firebase_project_id != EXPECTED_PROJECT_ID:
        emit("Preflight failed: FIREBASE_PROJECT_ID does not match the local Web Admin project.")
        return 1
    if settings.super_admin_uid != EXPECTED_SUPER_ADMIN_UID:
        emit("Preflight failed: SUPER_ADMIN_UID does not match the configured project owner UID.")
        return 1
    if settings.cloud_sql_connection_name:
        emit("Preflight failed: local startup does not allow a Cloud SQL connection.")
        return 1

    try:
        database_url = settings.get_database_url()
        parsed_url = make_url(database_url)
    except Exception as error:
        emit(f"Preflight failed: local DATABASE_URL is invalid ({type(error).__name__}).")
        return 1

    if parsed_url.drivername != "postgresql+psycopg" or parsed_url.host not in LOCAL_DATABASE_HOSTS:
        emit("Preflight failed: DATABASE_URL must target local PostgreSQL using psycopg.")
        return 1

    password = parsed_url.password or ""
    if any(marker in password.upper() for marker in PLACEHOLDER_MARKERS):
        emit("Preflight failed: DATABASE_URL still contains an example password placeholder.")
        return 1

    engine = None
    try:
        engine = engine_factory(database_url, pool_pre_ping=True, connect_args={"connect_timeout": 3})
        with engine.connect() as connection:
            connection.execute(text("SELECT 1"))
    except Exception as error:
        emit(f"Preflight failed: local PostgreSQL check failed ({_db_failure_category(error)}).")
        return 1
    finally:
        if engine is not None:
            engine.dispose()

    emit("Local configuration and PostgreSQL connectivity are ready.")
    return 0


def main() -> int:
    try:
        settings = get_settings()
    except Exception as error:
        emit_fields = getattr(error, "errors", None)
        fields = []
        if callable(emit_fields):
            try:
                fields = sorted({".".join(str(part) for part in item.get("loc", ())) for item in emit_fields()})
            except Exception:
                fields = []
        suffix = f"; fields={','.join(fields)}" if fields else ""
        print(f"Preflight failed: Backend settings are invalid ({type(error).__name__}){suffix}.")
        return 1
    return run_preflight(settings)


if __name__ == "__main__":
    raise SystemExit(main())

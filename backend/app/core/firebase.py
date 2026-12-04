
from pathlib import Path

import firebase_admin
from firebase_admin import auth, credentials

from app.core.config import get_settings


def _require_configured_project(app, expected_project_id):
    options = getattr(app, "options", None)

    actual_project_id = (
        options.get("projectId")
        if options is not None and hasattr(options, "get")
        else None
    )

    if actual_project_id != expected_project_id:
        raise RuntimeError(
            "Initialized Firebase Admin app does not match FIREBASE_PROJECT_ID."
        )

    return app


def get_firebase_app() -> firebase_admin.App:
    settings = get_settings()

    try:
        app = firebase_admin.get_app()
    except ValueError:
        app = None

    if app is not None:
        return _require_configured_project(app, settings.firebase_project_id)

    credential_path = settings.firebase_credentials_path

    if credential_path:
        path = Path(credential_path)

        if not path.is_absolute():
            path = Path.cwd() / path

        if not path.is_file():
            raise FileNotFoundError(
                "Firebase service account file was not found."
            )

        credential = credentials.Certificate(str(path))
    else:
        # Use Application Default Credentials in deployed environments.
        credential = credentials.ApplicationDefault()

    try:
        app = firebase_admin.initialize_app(
            credential,
            options={
                "projectId": settings.firebase_project_id,
            },
        )
    except ValueError:
        app = firebase_admin.get_app()

    return _require_configured_project(app, settings.firebase_project_id)


def get_firebase_auth():
    app = get_firebase_app()
    return auth, app

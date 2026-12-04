import pytest

from app.core import firebase
from app.core.config import Settings


class FakeApp:
    def __init__(self, project_id):
        self.options = {"projectId": project_id}


class FakeSettings:
    firebase_project_id = "mmra-dev"
    firebase_credentials_path = None


def test_existing_firebase_admin_app_must_match_configured_project(monkeypatch):
    app = FakeApp("mmra-dev")
    monkeypatch.setattr(firebase, "get_settings", lambda: FakeSettings())
    monkeypatch.setattr(firebase.firebase_admin, "get_app", lambda: app)

    assert firebase.get_firebase_app() is app


def test_existing_firebase_admin_app_for_wrong_project_fails_closed(monkeypatch):
    app = FakeApp("dattcnpm-f9925")
    monkeypatch.setattr(firebase, "get_settings", lambda: FakeSettings())
    monkeypatch.setattr(firebase.firebase_admin, "get_app", lambda: app)

    with pytest.raises(RuntimeError, match="does not match FIREBASE_PROJECT_ID"):
        firebase.get_firebase_app()


def test_new_firebase_admin_app_uses_configured_project(monkeypatch):
    app = FakeApp("mmra-dev")
    initialize_args = {}

    def no_existing_app():
        raise ValueError("no default app")

    def initialize_app(credential, options):
        initialize_args["credential"] = credential
        initialize_args["options"] = options
        return app

    monkeypatch.setattr(firebase, "get_settings", lambda: FakeSettings())
    monkeypatch.setattr(firebase.firebase_admin, "get_app", no_existing_app)
    monkeypatch.setattr(firebase.credentials, "ApplicationDefault", lambda: object())
    monkeypatch.setattr(firebase.firebase_admin, "initialize_app", initialize_app)

    assert firebase.get_firebase_app() is app
    assert initialize_args["options"] == {"projectId": "mmra-dev"}


def test_settings_reads_firebase_configuration_from_environment(monkeypatch):
    monkeypatch.setenv("FIREBASE_PROJECT_ID", "mmra-dev")
    monkeypatch.setenv("SUPER_ADMIN_UID", "fkplxmjVZohr36y9uaYGOZuWzTx2")
    monkeypatch.setenv("OTP_PEPPER", "x" * 32)
    monkeypatch.setenv("RESET_TOKEN_PEPPER", "y" * 32)

    settings = Settings(_env_file=None)

    assert settings.firebase_project_id == "mmra-dev"
    assert settings.super_admin_uid == "fkplxmjVZohr36y9uaYGOZuWzTx2"


def test_settings_uses_dotenv_relative_to_process_working_directory():
    assert Settings.model_config["env_file"] == ".env"

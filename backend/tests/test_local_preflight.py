from scripts.local_preflight import run_preflight


class FakeSettings:
    firebase_project_id = "mmra-dev"
    super_admin_uid = "fkplxmjVZohr36y9uaYGOZuWzTx2"
    cloud_sql_connection_name = None

    def __init__(self, database_url):
        self.database_url = database_url

    def get_database_url(self):
        return self.database_url


class FakeConnection:
    def __enter__(self):
        return self

    def __exit__(self, *_args):
        return False

    def execute(self, _statement):
        return 1


class FakeEngine:
    def __init__(self):
        self.disposed = False

    def connect(self):
        return FakeConnection()

    def dispose(self):
        self.disposed = True


def test_local_preflight_accepts_matching_project_and_read_only_db_probe():
    engine = FakeEngine()
    messages = []

    result = run_preflight(
        FakeSettings("postgresql+psycopg://local-user:opaque@127.0.0.1:5433/mmra_db"),
        engine_factory=lambda *_args, **_kwargs: engine,
        emit=messages.append,
    )

    assert result == 0
    assert engine.disposed is True
    assert messages == ["Local configuration and PostgreSQL connectivity are ready."]


def test_local_preflight_rejects_example_password_without_connecting():
    messages = []
    engine_calls = []

    result = run_preflight(
        FakeSettings("postgresql+psycopg://local-user:CHANGE_ME@127.0.0.1:5433/mmra_db"),
        engine_factory=lambda *args, **kwargs: engine_calls.append((args, kwargs)),
        emit=messages.append,
    )

    assert result == 1
    assert engine_calls == []
    assert "placeholder" in messages[0]
    assert "CHANGE_ME" not in messages[0]


def test_local_preflight_rejects_remote_database_host():
    messages = []
    engine_calls = []

    result = run_preflight(
        FakeSettings("postgresql+psycopg://local-user:opaque@db.example.invalid:5432/mmra_db"),
        engine_factory=lambda *args, **kwargs: engine_calls.append((args, kwargs)),
        emit=messages.append,
    )

    assert result == 1
    assert engine_calls == []
    assert "local PostgreSQL" in messages[0]


def test_local_preflight_rejects_firebase_project_mismatch_before_database_access():
    settings = FakeSettings("postgresql+psycopg://local-user:opaque@127.0.0.1:5433/mmra_db")
    settings.firebase_project_id = "wrong-project"
    messages = []
    engine_calls = []

    result = run_preflight(
        settings,
        engine_factory=lambda *args, **kwargs: engine_calls.append((args, kwargs)),
        emit=messages.append,
    )

    assert result == 1
    assert engine_calls == []
    assert "FIREBASE_PROJECT_ID" in messages[0]


def test_local_preflight_db_failure_reports_category_without_credentials():
    messages = []

    class FailedEngine:
        def connect(self):
            raise RuntimeError("password authentication failed for user local-user")

        def dispose(self):
            pass

    result = run_preflight(
        FakeSettings("postgresql+psycopg://local-user:opaque@127.0.0.1:5433/mmra_db"),
        engine_factory=lambda *_args, **_kwargs: FailedEngine(),
        emit=messages.append,
    )

    assert result == 1
    assert "database_password_rejected" in messages[0]
    assert "opaque" not in messages[0]

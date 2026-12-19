import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

import database

database.engine = create_engine(
    "sqlite://",
    connect_args={"check_same_thread": False},
    poolclass=StaticPool,
)
database.SessionLocal = sessionmaker(
    autocommit=False,
    autoflush=False,
    bind=database.engine,
)

import app as api
from debate_engine import MODEL_CONFIG

client = TestClient(
    api.app,
    base_url="http://127.0.0.1:8000",
    client=("127.0.0.1", 50000),
)


@pytest.fixture(autouse=True)
def reset_database():
    database.Base.metadata.drop_all(bind=database.engine)
    database.Base.metadata.create_all(bind=database.engine)
    yield


def register_user(email="person@example.com"):
    response = client.post(
        "/api/auth/register",
        json={"full_name": "Test User", "email": email, "password": "correct horse battery"},
    )
    assert response.status_code == 200, response.text
    data = response.json()
    return data["access_token"], data["user"]


def auth(token):
    return {"Authorization": f"Bearer {token}"}


def companion_headers():
    origin = "http://127.0.0.1:8000"
    response = client.post("/api/ollama/pair", headers={"Origin": origin})
    assert response.status_code == 200, response.text
    return {
        "Origin": origin,
        "X-Synapse-Companion-Token": response.json()["token"],
    }


def test_registration_issues_hashed_revocable_session_and_profile():
    token, user = register_user()

    profile = client.get("/api/auth/me", headers=auth(token))
    assert profile.status_code == 200
    assert profile.json()["user"]["email"] == user["email"]

    update = client.patch(
        "/api/auth/me",
        headers=auth(token),
        json={"full_name": "Updated Name"},
    )
    assert update.status_code == 200
    assert update.json()["user"]["full_name"] == "Updated Name"

    with database.SessionLocal() as db:
        stored_user = db.query(database.User).filter_by(email=user["email"]).one()
        stored_session = db.query(database.AuthSession).one()
        assert stored_user.hashed_password.startswith("pbkdf2_sha256$")
        assert token != stored_session.token_hash
        assert database.hash_session_token(token) == stored_session.token_hash

    logout = client.post("/api/auth/logout", headers=auth(token))
    assert logout.status_code == 200
    assert client.get("/api/auth/me", headers=auth(token)).status_code == 401


def test_health_check_reports_database_readiness():
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_cors_allows_configured_local_origin_without_credentials():
    response = client.options(
        "/api/models",
        headers={
            "Origin": "https://synapse-ql9r.onrender.com",
            "Access-Control-Request-Method": "GET",
        },
    )

    assert response.status_code == 200
    assert response.headers["access-control-allow-origin"] == "https://synapse-ql9r.onrender.com"
    assert "access-control-allow-credentials" not in response.headers


def test_login_rehashes_legacy_password_and_otp_verification_issues_session(monkeypatch):
    with database.SessionLocal() as db:
        user = database.User(
            full_name="Legacy User",
            email="legacy@example.com",
            hashed_password="legacy-salt:" + __import__("hashlib").sha256(
                b"legacy-saltcorrect horse battery"
            ).hexdigest(),
        )
        db.add(user)
        db.commit()

    login_response = client.post(
        "/api/auth/login",
        json={"email": "LEGACY@example.com", "password": "correct horse battery"},
    )
    assert login_response.status_code == 200, login_response.text
    assert login_response.json()["access_token"]
    with database.SessionLocal() as db:
        assert db.query(database.User).filter_by(email="legacy@example.com").one().hashed_password.startswith(
            "pbkdf2_sha256$"
        )

    monkeypatch.setattr(api, "verify_otp", lambda target, code: code == "123456")
    response = client.post(
        "/api/auth/verify-otp",
        json={"target": "new@example.com", "code": "123456", "full_name": "OTP User"},
    )
    assert response.status_code == 200
    assert response.json()["access_token"]
    assert response.json()["user"]["email"] == "new@example.com"


def test_user_scoped_history_save_and_analytics(monkeypatch):
    class FakeDebateEngine:
        def __init__(self, mode, debate_mode):
            self.mode = mode
            self.debate_mode = debate_mode

        async def run_round_1(self, question):
            return {agent: f"{agent} opening" for agent in ("alpha", "beta", "gamma")}

        async def run_round_2(self, question, round1):
            return {agent: f"{agent} rebuttal" for agent in ("alpha", "beta", "gamma")}

        async def run_judge_evaluation(self, question, round1, round2):
            return {
                "synthesis": "Judge synthesis from the backend.",
                "winner": "beta",
                "scores": {"beta": {"factual": 8.5}},
            }

    monkeypatch.setattr(api, "DebateEngine", FakeDebateEngine)
    monkeypatch.setattr(
        api.ollama_companion,
        "_fetch_installed_models",
        lambda: sorted(set(MODEL_CONFIG["ollama"].values())),
    )
    monkeypatch.setattr(
        api,
        "notify_debate_completion",
        lambda *args: pytest.fail("Local inference must not email debate prompts or results."),
    )
    token_a, _ = register_user()
    token_b, _ = register_user("other@example.com")
    local_headers = companion_headers()

    run = client.post(
        "/api/debate/run",
        headers={**auth(token_a), **local_headers},
        json={
            "question": "A real route test",
            "mode": "ollama",
            "debate_mode": "deep",
            "recipient": "person@example.com",
        },
    )
    assert run.status_code == 200, run.text
    result = run.json()
    assert result["history_id"]
    assert result["evaluation"]["synthesis"] == "Judge synthesis from the backend."
    assert result["email_notification_status"] == "not_requested"

    history_a = client.get("/api/debate/history", headers=auth(token_a)).json()
    history_b = client.get("/api/debate/history", headers=auth(token_b)).json()
    assert history_a["total"] == 1
    assert history_a["items"][0]["round1"]["alpha"] == "alpha opening"
    assert history_a["items"][0]["winner"] == "beta"
    assert history_b["total"] == 0

    save = client.post(
        "/api/debate/save",
        headers=auth(token_a),
        json={
            "question": "A real route test",
            "mode": "ollama",
            "debate_mode": "deep",
            "r1": result["round1"],
            "r2": result["round2"],
            "scores": result["evaluation"]["scores"],
            "synthesis": result["evaluation"]["synthesis"],
            "winner": result["evaluation"]["winner"],
            "history_id": result["history_id"],
        },
    )
    assert save.status_code == 200, save.text
    assert save.json()["id"] == result["history_id"]
    assert client.get("/api/debate/saved", headers=auth(token_a)).json()["total"] == 1
    assert client.get("/api/debate/saved", headers=auth(token_b)).json()["total"] == 0
    assert client.post(
        "/api/debate/save",
        headers=auth(token_b),
        json={
            "question": "A real route test",
            "mode": "ollama",
            "r1": result["round1"],
            "r2": result["round2"],
            "scores": {},
            "synthesis": "not owned",
            "history_id": result["history_id"],
        },
    ).status_code == 404

    analytics = client.get("/api/analytics", headers=auth(token_a)).json()
    assert analytics == {"total_debates": 1, "saved_debates": 1, "by_engine": {"ollama": 1}}
    assert client.get("/api/analytics", headers=auth(token_b)).json()["total_debates"] == 0

    notification_list = client.get("/api/notifications", headers=auth(token_a)).json()
    assert notification_list["total"] == 1
    notification_id = notification_list["items"][0]["id"]
    assert client.patch(
        f"/api/notifications/{notification_id}/read",
        headers=auth(token_a),
    ).status_code == 200
    assert client.get("/api/notifications", headers=auth(token_a)).json()["unread_count"] == 0


def test_ollama_status_reports_loopback_installation_without_downloading(monkeypatch):
    monkeypatch.setattr(
        api.ollama_companion,
        "_fetch_installed_models",
        lambda: sorted(set(MODEL_CONFIG["ollama"].values())),
    )

    response = client.get("/api/ollama/status", headers=companion_headers())

    assert response.status_code == 200
    assert response.json()["state"] == "ready"
    assert response.json()["available"] is True
    assert response.json()["missing_models"] == []


def test_ollama_status_reports_missing_models_without_installing_them(monkeypatch):
    monkeypatch.setattr(api.ollama_companion, "_fetch_installed_models", lambda: [])

    response = client.get("/api/ollama/status", headers=companion_headers())

    assert response.status_code == 200
    assert response.json()["state"] == "missing_models"
    assert response.json()["available"] is False
    assert set(response.json()["missing_models"]) == set(MODEL_CONFIG["ollama"].values())


def test_ollama_companion_rejects_non_loopback_and_untrusted_origins():
    remote_client = TestClient(
        api.app,
        base_url="http://127.0.0.1:8000",
        client=("192.0.2.10", 50000),
    )
    assert remote_client.get("/api/ollama/status").status_code == 403
    assert client.get(
        "/api/ollama/status",
        headers={"Origin": "https://attacker.example"},
    ).status_code == 403
    assert client.post("/api/ollama/pair").status_code == 403
    assert client.get("/api/ollama/status").status_code == 401


def test_ollama_run_fails_explicitly_when_models_are_missing(monkeypatch):
    monkeypatch.setattr(api.ollama_companion, "_fetch_installed_models", lambda: [])

    class FakeDebateEngine:
        def __init__(self, mode, debate_mode):
            self.mode = mode

        async def run_round_1(self, question):
            pytest.fail("Inference must not start when configured models are missing.")

    monkeypatch.setattr(api, "DebateEngine", FakeDebateEngine)

    response = client.post(
        "/api/debate/run",
        headers=companion_headers(),
        json={"question": "Local-only test", "mode": "ollama"},
    )

    assert response.status_code == 503
    assert "will not download models automatically" in response.json()["detail"]


def test_notification_preferences_and_actual_model_catalogue(monkeypatch):
    token, _ = register_user()
    response = client.put(
        "/api/notifications/preferences",
        headers=auth(token),
        json={"email_enabled": True, "email": "alerts@example.com"},
    )
    assert response.status_code == 200
    assert response.json() == {"email_enabled": True, "email": "alerts@example.com"}

    calls = []

    def send_notification(recipient, question, synthesis):
        calls.append(recipient)
        return True

    monkeypatch.setattr(api, "notify_debate_completion", send_notification)

    class FakeDebateEngine:
        def __init__(self, mode, debate_mode):
            self.mode = mode
            self.debate_mode = debate_mode

        async def run_round_1(self, question):
            return {"alpha": "a", "beta": "b", "gamma": "g"}

        async def run_round_2(self, question, round1):
            return {"alpha": "a2", "beta": "b2", "gamma": "g2"}

        async def run_judge_evaluation(self, question, round1, round2):
            return {"synthesis": "Returned synthesis", "winner": None, "scores": {}}

    monkeypatch.setattr(api, "DebateEngine", FakeDebateEngine)
    run = client.post(
        "/api/debate/run",
        headers=auth(token),
        json={"question": "Notify me"},
    )
    assert run.status_code == 200
    assert calls == ["alerts@example.com"]
    assert run.json()["email_notification_status"] == "sent"
    assert run.json()["history_id"]

    catalogue = client.get("/api/models").json()
    for mode, models in MODEL_CONFIG.items():
        entry = next(item for item in catalogue["engines"] if item["mode"] == mode)
        assert {item["agent"]: item["model"] for item in entry["models"]} == models


def test_anonymous_debates_are_not_written_to_account_history(monkeypatch):
    class FakeDebateEngine:
        def __init__(self, mode, debate_mode):
            self.mode = mode
            self.debate_mode = debate_mode

        async def run_round_1(self, question):
            return {"alpha": "a", "beta": "b", "gamma": "g"}

        async def run_round_2(self, question, round1):
            return {"alpha": "a2", "beta": "b2", "gamma": "g2"}

        async def run_judge_evaluation(self, question, round1, round2):
            return {"synthesis": "Returned synthesis", "winner": None, "scores": {}}

    monkeypatch.setattr(api, "DebateEngine", FakeDebateEngine)
    run = client.post("/api/debate/run", json={"question": "Anonymous"})
    assert run.status_code == 200
    assert run.json()["history_id"] is None
    assert client.get("/api/debate/history").status_code == 401

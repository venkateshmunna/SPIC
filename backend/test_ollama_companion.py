import asyncio

from debate_engine import MODEL_CONFIG
from ollama_companion import OllamaCompanion


def test_status_is_checked_on_demand_and_lists_required_models(monkeypatch):
    companion = OllamaCompanion(enabled=True)
    calls = []
    monkeypatch.setattr(
        companion,
        "_fetch_installed_models",
        lambda: calls.append("probe") or sorted(set(MODEL_CONFIG["ollama"].values())),
    )

    status = asyncio.run(companion.status())

    assert calls == ["probe"]
    assert status["state"] == "ready"
    assert status["available"] is True
    assert status["missing_models"] == []


def test_local_inference_is_busy_only_for_the_active_request(monkeypatch):
    companion = OllamaCompanion(enabled=True)
    monkeypatch.setattr(
        companion,
        "_fetch_installed_models",
        lambda: sorted(set(MODEL_CONFIG["ollama"].values())),
    )
    token = companion.pair()

    async def run():
        async with companion.local_inference(token):
            return await companion.status()

    status = asyncio.run(run())
    assert status["state"] == "busy"
    assert status["available"] is False
    assert companion._active_requests == 0


def test_companion_rejects_non_loopback_ollama_host():
    companion = OllamaCompanion(enabled=True, host="http://192.168.1.20:11434")

    status = asyncio.run(companion.status())

    assert status["state"] == "unavailable"
    assert status["available"] is False


def test_pairing_token_expires_and_shutdown_revokes_it():
    companion = OllamaCompanion(enabled=True)
    token = companion.pair()
    assert companion.is_authorized(token)

    companion._pairing_token_expires_at = 0
    assert not companion.is_authorized(token)

    asyncio.run(companion.shutdown())
    assert not companion.is_authorized(token)

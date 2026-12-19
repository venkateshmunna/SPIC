import asyncio
import hmac
import ipaddress
import json
import os
import secrets
import time
import urllib.error
import urllib.request
from contextlib import asynccontextmanager
from typing import Optional
from urllib.parse import urlparse

from debate_engine import MODEL_CONFIG, OLLAMA_HOST


def _is_loopback_host(host: str) -> bool:
    if host.lower() == "localhost":
        return True
    try:
        return ipaddress.ip_address(host).is_loopback
    except ValueError:
        return False


class OllamaCompanionError(RuntimeError):
    pass


class OllamaCompanion:
    """On-demand loopback bridge; it never starts or stops the Ollama daemon."""

    def __init__(self, enabled: Optional[bool] = None, host: str = OLLAMA_HOST):
        configured_enabled = os.getenv("SYNAPSE_OLLAMA_COMPANION_ENABLED", "true").lower()
        self.enabled = enabled if enabled is not None else configured_enabled not in {"0", "false", "no"}
        self.host = host.rstrip("/")
        self._active_requests = 0
        self._closed = False
        self._inference_lock = asyncio.Lock()
        self._pairing_token: Optional[str] = None
        self._pairing_token_expires_at = 0.0

    def pair(self) -> str:
        if not self.enabled or self._closed:
            raise OllamaCompanionError("The local Ollama companion is not available.")
        self._pairing_token = secrets.token_urlsafe(32)
        self._pairing_token_expires_at = time.monotonic() + 10 * 60
        return self._pairing_token

    def is_authorized(self, token: Optional[str]) -> bool:
        return bool(
            self._pairing_token
            and time.monotonic() < self._pairing_token_expires_at
            and token
            and hmac.compare_digest(self._pairing_token, token)
        )

    def _configured_local_host(self) -> bool:
        parsed = urlparse(self.host)
        return parsed.scheme in {"http", "https"} and bool(parsed.hostname) and _is_loopback_host(parsed.hostname)

    def _fetch_installed_models(self) -> list[str]:
        if not self._configured_local_host():
            raise OSError("Ollama companion only supports a loopback Ollama host.")
        request = urllib.request.Request(
            f"{self.host}/api/tags",
            headers={"Accept": "application/json"},
        )
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        with opener.open(request, timeout=2) as response:
            payload = json.loads(response.read().decode("utf-8"))
        if not isinstance(payload, dict):
            raise ValueError("Ollama returned an invalid response.")
        models = payload.get("models")
        if not isinstance(models, list):
            raise ValueError("Ollama returned an invalid model list.")
        return sorted({
            model["name"]
            for model in models
            if isinstance(model, dict) and isinstance(model.get("name"), str)
        })

    async def status(self) -> dict:
        required_models = sorted(set(MODEL_CONFIG["ollama"].values()))
        if not self.enabled:
            return {
                "state": "disabled",
                "connected": False,
                "available": False,
                "active_requests": 0,
                "installed_models": [],
                "required_models": required_models,
                "missing_models": required_models,
                "message": "Ollama Local is disabled on this backend.",
            }
        if self._closed:
            return {
                "state": "stopped",
                "connected": False,
                "available": False,
                "active_requests": 0,
                "installed_models": [],
                "required_models": required_models,
                "missing_models": required_models,
                "message": "The local inference bridge is shutting down.",
            }
        try:
            installed_models = await asyncio.to_thread(self._fetch_installed_models)
        except (OSError, urllib.error.URLError, TimeoutError, ValueError, json.JSONDecodeError):
            return {
                "state": "unavailable",
                "connected": False,
                "available": False,
                "active_requests": self._active_requests,
                "installed_models": [],
                "required_models": required_models,
                "missing_models": required_models,
                "message": "Ollama is not reachable on this laptop. Start your existing Ollama installation and try again.",
            }

        missing_models = sorted(set(required_models) - set(installed_models))
        connected = True
        available = not missing_models and self._active_requests == 0
        if self._active_requests:
            state = "busy"
            message = "A local debate is currently using Ollama."
        elif missing_models:
            state = "missing_models"
            message = "Some configured Ollama models are not installed. SYNAPSE will not download models automatically."
        else:
            state = "ready"
            message = "Ollama is connected and all configured models are installed."
        return {
            "state": state,
            "connected": connected,
            "available": available,
            "active_requests": self._active_requests,
            "installed_models": installed_models,
            "required_models": required_models,
            "missing_models": missing_models,
            "message": message,
        }

    @asynccontextmanager
    async def local_inference(self, token: Optional[str]):
        if not self.is_authorized(token):
            raise OllamaCompanionError("The local companion session expired. Check the Ollama connection and retry.")
        if self._inference_lock.locked():
            raise OllamaCompanionError("Another local debate is using Ollama. Wait for it to finish and retry.")
        async with self._inference_lock:
            current_status = await self.status()
            if not current_status["available"]:
                raise OllamaCompanionError(current_status["message"])
            self._active_requests += 1
            try:
                yield
            finally:
                self._active_requests -= 1

    async def shutdown(self) -> None:
        self._closed = True
        self._pairing_token = None
        self._pairing_token_expires_at = 0.0

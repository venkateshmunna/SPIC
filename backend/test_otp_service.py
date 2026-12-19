import json
from unittest.mock import MagicMock
from urllib.error import HTTPError

import otp_service


def test_send_email_code_posts_to_resend(monkeypatch):
    monkeypatch.setattr(otp_service, "RESEND_API_KEY", "re_test")
    monkeypatch.setattr(otp_service, "RESEND_FROM_EMAIL", "SYNAPSE <auth@example.com>")
    response = MagicMock()
    response.status = 200
    response_context = MagicMock()
    response_context.__enter__.return_value = response
    urlopen = MagicMock(return_value=response_context)
    monkeypatch.setattr(otp_service, "urlopen", urlopen)

    assert otp_service.send_email_code("user@example.com", "123456") is True

    request = urlopen.call_args.args[0]
    assert request.full_url == "https://api.resend.com/emails"
    assert request.get_header("Authorization") == "Bearer re_test"
    assert request.get_header("User-agent") == "SYNAPSE/1.0"
    payload = json.loads(request.data)
    assert payload["from"] == "SYNAPSE <auth@example.com>"
    assert payload["to"] == ["user@example.com"]
    assert payload["subject"] == "SYNAPSE Verification Code"
    assert "123456" in payload["text"]
    assert urlopen.call_args.kwargs["timeout"] == 10


def test_send_email_code_fails_when_resend_is_not_configured(monkeypatch):
    monkeypatch.setattr(otp_service, "RESEND_API_KEY", "")
    monkeypatch.setattr(otp_service, "RESEND_FROM_EMAIL", "SYNAPSE <auth@example.com>")
    urlopen = MagicMock()
    monkeypatch.setattr(otp_service, "urlopen", urlopen)

    assert otp_service.send_email_code("user@example.com", "123456") is False
    urlopen.assert_not_called()


def test_send_email_code_fails_when_resend_rejects_request(monkeypatch):
    monkeypatch.setattr(otp_service, "RESEND_API_KEY", "re_test")
    monkeypatch.setattr(otp_service, "RESEND_FROM_EMAIL", "SYNAPSE <auth@example.com>")
    monkeypatch.setattr(
        otp_service,
        "urlopen",
        MagicMock(side_effect=HTTPError(None, 401, "Unauthorized", None, None)),
    )

    assert otp_service.send_email_code("user@example.com", "123456") is False

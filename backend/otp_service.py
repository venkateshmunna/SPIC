import os
import re
import secrets
import time
import json
import logging
from typing import Any, Dict
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from dotenv import load_dotenv

load_dotenv()

# In-memory OTP storage: { "target": {"otp": "123456", "expires_at": timestamp} }
OTP_STORE = {}

RESEND_API_KEY = os.getenv("RESEND_API_KEY")
RESEND_FROM_EMAIL = os.getenv("RESEND_FROM_EMAIL", "").strip()
RESEND_EMAILS_URL = "https://api.resend.com/emails"

FAST2SMS_API_KEY = os.getenv("FAST2SMS_API_KEY", "").strip()
FAST2SMS_DLT_SENDER_ID = os.getenv("FAST2SMS_DLT_SENDER_ID", "").strip()
FAST2SMS_DLT_MESSAGE_ID = os.getenv("FAST2SMS_DLT_MESSAGE_ID", "").strip()
FAST2SMS_DLT_URL = "https://www.fast2sms.com/dev/bulkV2"
logger = logging.getLogger(__name__)

def generate_otp(target: str) -> str:
    """Generates a cryptographically secure 6-digit OTP valid for 5 minutes."""
    otp = f"{secrets.randbelow(900000) + 100000}"
    OTP_STORE[target.strip().lower()] = {
        "otp": otp,
        "expires_at": time.time() + 300,
        "attempts": 0,
    }
    return otp

def verify_otp(target: str, user_otp: str) -> bool:
    key = target.strip().lower()
    entry = OTP_STORE.get(key)
    if not entry:
        return False
    if time.time() > entry["expires_at"]:
        del OTP_STORE[key]
        return False
    if entry["otp"] == user_otp.strip():
        del OTP_STORE[key]
        return True
    entry["attempts"] += 1
    if entry["attempts"] >= 5:
        del OTP_STORE[key]
    return False


def discard_otp(target: str) -> None:
    OTP_STORE.pop(target.strip().lower(), None)

def send_email_code(to_email: str, code: str) -> bool:
    if not RESEND_API_KEY or not RESEND_FROM_EMAIL:
        logger.error("OTP email delivery is unavailable because Resend is not configured.")
        return False

    body = (
        f"Hello,\n\n"
        f"Your 6-digit verification code for SYNAPSE is: {code}\n"
        f"This code will expire in 5 minutes.\n\n"
        f"If you did not request this, please ignore this message."
    )
    request = Request(
        RESEND_EMAILS_URL,
        data=json.dumps(
            {
                "from": RESEND_FROM_EMAIL,
                "to": [to_email],
                "subject": "SYNAPSE Verification Code",
                "text": body,
            }
        ).encode("utf-8"),
        headers={
            "Authorization": f"Bearer {RESEND_API_KEY}",
            "Content-Type": "application/json",
            "Accept": "application/json",
            "User-Agent": "SYNAPSE/1.0",
        },
        method="POST",
    )

    try:
        with urlopen(request, timeout=10) as response:
            if not 200 <= response.status < 300:
                logger.error("Resend rejected OTP email delivery (HTTP %s).", response.status)
                return False
        return True
    except HTTPError as error:
        logger.error("Resend rejected OTP email delivery (HTTP %s).", error.code)
        return False
    except URLError as error:
        logger.error("Resend OTP email request failed: %s", error.reason)
        return False
    except Exception:
        logger.exception("Resend OTP email delivery failed.")
        return False

def normalize_indian_mobile(phone: str) -> str:
    value = phone.strip()
    if value.startswith("+91"):
        value = value[3:]
    elif value.startswith("91") and len(value) == 12:
        value = value[2:]
    if not re.fullmatch(r"[6-9]\d{9}", value):
        raise ValueError("Enter a valid 10-digit Indian mobile number, optionally prefixed with +91.")
    return value


def send_fast2sms_dlt(phone: str, variables: str) -> None:
    mobile = normalize_indian_mobile(phone)
    if not FAST2SMS_API_KEY:
        raise RuntimeError("FAST2SMS_API_KEY is not configured in backend/.env.")
    if not FAST2SMS_DLT_SENDER_ID or not FAST2SMS_DLT_MESSAGE_ID:
        raise RuntimeError(
            "FAST2SMS_DLT_SENDER_ID and FAST2SMS_DLT_MESSAGE_ID must be configured "
            "to send SMS notifications."
        )
    if not FAST2SMS_DLT_MESSAGE_ID.isdigit():
        raise RuntimeError("FAST2SMS_DLT_MESSAGE_ID must be the numeric ID of an approved DLT template.")

    _send_fast2sms_request(
        FAST2SMS_DLT_URL,
        {
            "sender_id": FAST2SMS_DLT_SENDER_ID,
            "message": int(FAST2SMS_DLT_MESSAGE_ID),
            "variables_values": variables,
            "route": "dlt",
            "numbers": mobile,
        }
    )


def _send_fast2sms_request(url: str, payload: Dict[str, Any]) -> Dict[str, Any]:
    request = Request(
        url,
        data=json.dumps(payload).encode("utf-8"),
        headers={
            "Authorization": FAST2SMS_API_KEY,
            "Content-Type": "application/json",
            "Accept": "application/json",
        },
        method="POST",
    )
    http_status = None
    try:
        with urlopen(request, timeout=15) as response:
            response_body = response.read().decode("utf-8")
    except HTTPError as error:
        http_status = error.code
        response_body = error.read().decode("utf-8", errors="replace")
    except URLError as error:
        raise RuntimeError(f"Fast2SMS request failed: {error.reason}") from error

    try:
        result = json.loads(response_body)
    except json.JSONDecodeError as error:
        raise RuntimeError("Fast2SMS returned an invalid response.") from error
    if not isinstance(result, dict):
        raise RuntimeError("Fast2SMS returned an unexpected response.")
    if http_status is not None or not result.get("return"):
        message = result.get("message", "Request was rejected.")
        if isinstance(message, list):
            message = "; ".join(str(item) for item in message)
        status_text = f" (HTTP {http_status})" if http_status is not None else ""
        raise RuntimeError(f"Fast2SMS rejected the request{status_text}: {message}")
    return result
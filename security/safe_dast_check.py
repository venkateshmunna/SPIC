"""Non-destructive, defensive HTTP security posture verifier for SYNAPSE API.

Performs read-only checks ONLY (no injection payloads, no brute force,
no data creation or modification):
  - Health endpoint status & error hygiene
  - Authentication enforcement on protected endpoints (expects 401)
  - Invalid bearer token rejection (expects 401)
  - Local companion endpoint protection (expects 401 or 403)
  - Presence of recommended HTTP security headers
  - CORS untrusted-origin & credentials check
  - Absence of obvious secret patterns in public /api/models response
"""

from __future__ import annotations

import argparse
import ipaddress
import json
import re
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urlparse

PROTECTED_GET_ENDPOINTS = [
    '/api/auth/me',
    '/api/debate/history',
    '/api/debate/saved',
    '/api/analytics',
    '/api/notifications',
    '/api/notifications/preferences',
]

SECURITY_HEADERS = [
    'strict-transport-security',
    'x-content-type-options',
    'x-frame-options',
    'content-security-policy',
    'referrer-policy',
]

SECRET_PATTERNS = re.compile(r'(gsk_[A-Za-z0-9]{16,}|re_[A-Za-z0-9_]{16,}|postgres(ql)?://[^"\'\s]+:[^"\'\s]+@)')


def _is_loopback(url: str) -> bool:
    host = (urlparse(url).hostname or '').lower()
    if host == 'localhost':
        return True
    try:
        return ipaddress.ip_address(host).is_loopback
    except ValueError:
        return False


def _http_get(url: str, headers: dict[str, str] | None = None, timeout: int = 8) -> tuple[int, dict[str, str], str]:
    req = urllib.request.Request(url, headers=headers or {}, method='GET')
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({})) if _is_loopback(url) else urllib.request.build_opener()
    try:
        with opener.open(req, timeout=timeout) as resp:
            return resp.status, {k.lower(): v for k, v in resp.headers.items()}, resp.read().decode('utf-8', errors='replace')
    except urllib.error.HTTPError as err:
        return err.code, {k.lower(): v for k, v in err.headers.items()}, err.read().decode('utf-8', errors='replace')
    except Exception as err:
        return 0, {}, str(err)


def run_checks(base_url: str) -> dict:
    base = base_url.rstrip('/')
    checks = []

    def record(check_id: str, title: str, endpoint: str, status: str, detail: str) -> None:
        checks.append({
            'id': check_id,
            'title': title,
            'endpoint': endpoint,
            'status': status,
            'detail': detail,
        })

    # 1. Health check & header posture
    code, headers, body = _http_get(f'{base}/health')
    record(
        'DAST-01',
        'Health endpoint reachable and sanitized',
        'GET /health',
        'PASS' if code == 200 and 'traceback' not in body.lower() else 'FAIL',
        f'HTTP {code}; body={body[:120]}',
    )

    for idx, hdr in enumerate(SECURITY_HEADERS, start=2):
        present = hdr in headers
        record(
            f'DAST-{idx:02d}',
            f'Security header present: {hdr}',
            'GET /health',
            'PASS' if present else 'WARN',
            headers.get(hdr, 'Missing header'),
        )

    # 2. Protected routes reject unauthenticated access
    seq = 7
    for ep in PROTECTED_GET_ENDPOINTS:
        code, _, _ = _http_get(f'{base}{ep}')
        record(
            f'DAST-{seq:02d}',
            'Unauthenticated request rejected',
            f'GET {ep}',
            'PASS' if code == 401 else 'FAIL',
            f'Expected 401, got HTTP {code}',
        )
        seq += 1

    # 3. Invalid bearer token rejected
    code, _, _ = _http_get(f'{base}/api/auth/me', headers={'Authorization': 'Bearer invalid-verification-token'})
    record(
        f'DAST-{seq:02d}',
        'Invalid bearer token rejected',
        'GET /api/auth/me',
        'PASS' if code == 401 else 'FAIL',
        f'Expected 401, got HTTP {code}',
    )
    seq += 1

    # 4. Ollama companion endpoint rejects unpaired access
    code, _, _ = _http_get(f'{base}/api/ollama/status', headers={'Origin': 'https://untrusted.example'})
    record(
        f'DAST-{seq:02d}',
        'Ollama status rejects untrusted origin / unpaired call',
        'GET /api/ollama/status',
        'PASS' if code in {401, 403} else 'FAIL',
        f'Expected 401/403, got HTTP {code}',
    )
    seq += 1

    # 5. CORS check on untrusted origin
    code, cors_headers, _ = _http_get(f'{base}/api/models', headers={'Origin': 'https://untrusted.example'})
    acao = cors_headers.get('access-control-allow-origin', '')
    acac = cors_headers.get('access-control-allow-credentials', '').lower()
    cors_safe = not (acao == 'https://untrusted.example' and acac == 'true') and acao != 'https://untrusted.example'
    record(
        f'DAST-{seq:02d}',
        'CORS does not reflect untrusted origin',
        'GET /api/models',
        'PASS' if cors_safe else 'FAIL',
        f'ACAO={acao or "(none)"}, ACAC={acac or "(none)"}',
    )
    seq += 1

    # 6. Public /api/models secret leak check
    code, _, models_body = _http_get(f'{base}/api/models')
    leaked = bool(SECRET_PATTERNS.search(models_body))
    record(
        f'DAST-{seq:02d}',
        'Public model catalogue exposes no secrets',
        'GET /api/models',
        'PASS' if code == 200 and not leaked else 'FAIL',
        f'HTTP {code}; secret_pattern_match={leaked}',
    )

    counts = {
        'pass': sum(1 for c in checks if c['status'] == 'PASS'),
        'warn': sum(1 for c in checks if c['status'] == 'WARN'),
        'fail': sum(1 for c in checks if c['status'] == 'FAIL'),
    }
    return {
        'target': base,
        'executedAt': datetime.now(timezone.utc).isoformat(),
        'mode': 'non-destructive read-only defensive check',
        'counts': counts,
        'checks': checks,
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument('--base-url', required=True, help='Running API base URL, e.g. http://127.0.0.1:8000')
    parser.add_argument('--out', default='Vulnerability Test Results/dast-results.json')
    args = parser.parse_args()

    result = run_checks(args.base_url)
    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(result, indent=2), encoding='utf-8')
    print(f"[DAST] Saved {out_path} (pass={result['counts']['pass']} warn={result['counts']['warn']} fail={result['counts']['fail']})")


if __name__ == '__main__':
    main()

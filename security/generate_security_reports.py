"""Generates the complete student-friendly security assessment reports under:
  Vulnerability Test Results/
    - security-review.md
    - executive-summary.md
    - dependency-report.md
    - endpoint-inventory.xlsx (4 sheets)
    - findings.xlsx (4 sheets)

Every finding, endpoint, and dependency entry is grounded directly in the
analyzed SYNAPSE repository source code.
"""

from __future__ import annotations

import json
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / 'Vulnerability Test Results'
sys.path.insert(0, str(ROOT / 'scripts'))
sys.path.insert(0, str(ROOT / 'security'))

from detect_stack import detect_stack  # noqa: E402
from xlsx_writer import SheetSpec, write_workbook  # noqa: E402


ENDPOINTS = [
    ('/health', 'GET', 'No', 'Public', 'backend/app.py:65', 'Database readiness probe (SELECT 1); excluded from OpenAPI schema'),
    ('/app/*', 'GET', 'No', 'Public', 'backend/app.py:71', 'Static file mount serving frontend directory'),
    ('/api/auth/request-otp', 'POST', 'No', 'Public', 'backend/app.py:304', 'Generates 6-digit OTP and sends via Resend API'),
    ('/api/auth/verify-otp', 'POST', 'No', 'Public', 'backend/app.py:318', 'Verifies OTP, creates/loads user, issues revocable Bearer session'),
    ('/api/auth/register', 'POST', 'No', 'Public', 'backend/app.py:339', 'Creates user with PBKDF2-SHA256 hash and issues Bearer session'),
    ('/api/auth/login', 'POST', 'No', 'Public', 'backend/app.py:359', 'Verifies password, upgrades legacy SHA-256 hash, issues session'),
    ('/api/auth/me', 'GET', 'Yes (Bearer)', 'Authenticated User', 'backend/app.py:373', 'Returns current user profile (id, full_name, email)'),
    ('/api/auth/me', 'PATCH', 'Yes (Bearer)', 'Authenticated User', 'backend/app.py:377', 'Updates authenticated user full_name'),
    ('/api/auth/logout', 'POST', 'Yes (Bearer)', 'Authenticated User', 'backend/app.py:390', 'Sets revoked_at on current AuthSession'),
    ('/api/ollama/pair', 'POST', 'Loopback + Origin', 'Localhost Browser', 'backend/app.py:400', 'Issues 10-minute in-memory companion token for loopback clients'),
    ('/api/ollama/status', 'GET', 'Loopback + Companion Token', 'Localhost Paired Client', 'backend/app.py:413', 'Checks local Ollama daemon and required models without downloading'),
    ('/api/debate/run', 'POST', 'Optional Bearer (Companion Token if ollama)', 'Public / User', 'backend/app.py:426', 'Executes 2-round multi-LLM debate + Judge synthesis + optional email/SMS'),
    ('/api/debate/save', 'POST', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:513', 'Bookmarks existing owned history_id or inserts client-supplied debate'),
    ('/api/debate/history', 'GET', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:551', 'Paginated history scoped to auth.user.id'),
    ('/api/debate/saved', 'GET', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:561', 'Paginated saved debates scoped to auth.user.id'),
    ('/api/debate/saved/{debate_id}', 'DELETE', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:570', 'Unbookmarks owned saved debate (is_saved = 0)'),
    ('/api/models', 'GET', 'No', 'Public', 'backend/app.py:587', 'Returns MODEL_CONFIG engine/agent catalogue'),
    ('/api/analytics', 'GET', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:603', 'Returns debate counts and engine breakdown for auth.user.id'),
    ('/api/notifications/preferences', 'GET', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:623', 'Reads completion email notification preference'),
    ('/api/notifications/preferences', 'PUT', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:636', 'Updates completion email notification preference'),
    ('/api/notifications', 'GET', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:656', 'Paginated notifications list + unread count for auth.user.id'),
    ('/api/notifications/{notification_id}/read', 'PATCH', 'Yes (Bearer)', 'Authenticated User (Owner)', 'backend/app.py:687', 'Marks owned notification as read'),
]

FINDINGS = [
    {
        'id': 'SEC-001',
        'severity': 'High',
        'type': 'Broken Access Control / Unauthenticated Resource & Notification Relay Abuse',
        'cwe': 'CWE-306 / CWE-770',
        'file': 'backend/app.py:426-504',
        'endpoint': 'POST /api/debate/run',
        'description': (
            'The debate execution endpoint uses get_optional_auth, allowing unauthenticated callers to trigger '
            '7 paid Groq Cloud LLM inference calls per request. Additionally, lines 482-491 accept an arbitrary '
            'req.recipient email or phone number from anonymous callers and send completion notifications '
            'containing user-supplied motion text.'
        ),
        'scenario': (
            'An unauthenticated remote client could repeatedly invoke debate execution to exhaust Groq API quotas '
            '(denial-of-wallet) or supply third-party email addresses/phone numbers in recipient to trigger '
            'unsolicited outbound emails or SMS messages via the configured SMTP/Fast2SMS accounts.'
        ),
        'impact': 'API cost exhaustion, service unavailability, spam/phishing reputation damage, SMTP/SMS account suspension.',
        'fix': (
            'Require authenticated session (Depends(get_current_auth)) for Groq Cloud debates. Never accept an '
            'arbitrary recipient email/phone from request bodies; send notifications strictly to the authenticated '
            'user’s verified email or saved NotificationPreference. Apply per-user quotas and rate limits.'
        ),
    },
    {
        'id': 'SEC-002',
        'severity': 'High',
        'type': 'Missing Rate Limiting & Brute-Force Protection',
        'cwe': 'CWE-307 / CWE-799',
        'file': 'backend/app.py:304-371, 426-504; backend/otp_service.py:27-51',
        'endpoint': '/api/auth/request-otp, /api/auth/verify-otp, /api/auth/login, /api/auth/register, /api/debate/run',
        'description': (
            'No application-layer rate limiting middleware or per-IP/per-account throttling exists. Repeated calls '
            'to request-otp also overwrite the existing OTP_STORE entry, resetting the 5-attempt counter and '
            'enabling email-bombing against target addresses.'
        ),
        'scenario': (
            'Automated clients can send high-frequency requests to login, OTP generation, registration, or debate '
            'endpoints, enabling password guessing, OTP email flooding, Resend quota exhaustion, or memory growth.'
        ),
        'impact': 'Account takeover risk, email quota exhaustion, user inbox abuse, and backend availability degradation.',
        'fix': (
            'Add rate limiting (e.g., slowapi or gateway/reverse-proxy rules): limit request-otp (e.g., 3/15min per email '
            'and 10/hour per IP with cooldown), verify-otp, login (exponential backoff / temporary lockout), and '
            'debate/run. Store OTP state and rate-limit counters in Redis or PostgreSQL for multi-instance safety.'
        ),
    },
    {
        'id': 'SEC-003',
        'severity': 'High',
        'type': 'DOM-Based / Stored Cross-Site Scripting (XSS) via Unescaped innerHTML',
        'cwe': 'CWE-79',
        'file': 'frontend/js/app.js:391-403, 416-424, 533-540, 258-265',
        'endpoint': 'Web Frontend (/app/)',
        'description': (
            'renderHistoryList() and renderSavedList() inject item.question and LLM-generated item.synthesis '
            'directly into innerHTML templates and inline onclick handlers (only replacing single quotes, leaving '
            'HTML tags, double quotes, and backslashes unescaped). renderExploreGrid() uses the same unsafe pattern.'
        ),
        'scenario': (
            'If a debate question or an indirect prompt-injected LLM synthesis contains HTML/script markup and is '
            'rendered on the History or Saved pages, the browser executes attacker-controlled markup in the app origin, '
            'potentially reading the plaintext bearer token from localStorage.'
        ),
        'impact': 'Session token theft (full account takeover on web), UI defacement, unauthorized API actions.',
        'fix': (
            'Replace innerHTML string interpolation with safe DOM construction (document.createElement, textContent, '
            'and addEventListener) matching renderQuickStartPrompts() in the same file. Add a strict Content-Security-Policy header.'
        ),
    },
    {
        'id': 'SEC-004',
        'severity': 'Medium',
        'type': 'Verbose Error Messages & Stack Trace Leakage',
        'cwe': 'CWE-209',
        'file': 'backend/app.py:509-511, 548-549; backend/debate_engine.py:117, 130',
        'endpoint': 'POST /api/debate/run, POST /api/debate/save',
        'description': (
            'Broad exception handlers return raw str(e) directly in HTTP 500 JSON responses and call '
            'traceback.print_exc(). Upstream Groq/Ollama exception strings also bubble directly to clients.'
        ),
        'scenario': (
            'When an unexpected database, serialization, or upstream API error occurs, clients receive internal '
            'exception text that may reveal table/column names, library versions, configuration state, or provider errors.'
        ),
        'impact': 'Information disclosure aiding targeted follow-on attacks and confusing end users.',
        'fix': (
            'Log full tracebacks strictly server-side using structured logging with a correlation ID, and return a '
            'generic HTTP 500 message ("Internal server error. Reference ID: <id>") to clients.'
        ),
    },
    {
        'id': 'SEC-005',
        'severity': 'Medium',
        'type': 'In-Memory OTP Store Risks, Non-Constant-Time Comparison & Missing Password Policy',
        'cwe': 'CWE-208 / CWE-400 / CWE-521',
        'file': 'backend/otp_service.py:15, 27-55; backend/app.py:339-357',
        'endpoint': 'POST /api/auth/request-otp, POST /api/auth/verify-otp, POST /api/auth/register',
        'description': (
            'OTP_STORE is an unbounded, un-locked process-local dictionary (lost on restart, not pruned of expired '
            'entries unless accessed). OTP comparison uses == instead of hmac.compare_digest. Registration accepts '
            'any non-empty password despite UI placeholder stating "Min. 8 characters".'
        ),
        'scenario': (
            'Flooding unique email targets grows OTP_STORE indefinitely in RAM. Users registering via the API can '
            'set trivial 1-character passwords, weakening authentication.'
        ),
        'impact': 'Memory exhaustion DoS, weak user credentials, minor timing side-channel, multi-worker OTP breakage.',
        'fix': (
            'Use hmac.compare_digest for OTP verification, periodically purge expired entries or store hashed OTPs '
            'with TTL in PostgreSQL/Redis, and enforce password length (e.g., 8-128 characters) server-side in Pydantic.'
        ),
    },
    {
        'id': 'SEC-006',
        'severity': 'Medium',
        'type': 'Web Token Storage in localStorage & Cross-User Local Data Leakage on Logout',
        'cwe': 'CWE-922 / CWE-613',
        'file': 'frontend/js/auth.js:1-26, 108, 144, 178; frontend/js/app.js:99, 384, 409',
        'endpoint': 'Web Frontend (/app/)',
        'description': (
            'The web client stores bearer access_token in plaintext localStorage and discards expires_at without '
            'checking expiry client-side. Auth.logout() clears synapse_active_session but leaves synapse_history '
            'and synapse_saved_debates intact in the browser.'
        ),
        'scenario': (
            'On a shared computer, a subsequent user signing into the web app sees the previous user’s locally '
            'cached debate history and bookmarks. Any XSS also trivially reads the bearer token from localStorage.'
        ),
        'impact': 'Local privacy exposure on shared browsers and increased blast radius of any web XSS finding.',
        'fix': (
            'Prefer HttpOnly, Secure, SameSite=Lax session cookies (with CSRF protection) or store expires_at and '
            'sync history from the authenticated backend API. Clear user-scoped localStorage keys on logout.'
        ),
    },
    {
        'id': 'SEC-007',
        'severity': 'Medium',
        'type': 'Missing HTTP Security Headers & Overly Broad CORS Allowances',
        'cwe': 'CWE-693 / CWE-942',
        'file': 'backend/app.py:55-61',
        'endpoint': 'All HTTP responses',
        'description': (
            'No middleware sets Strict-Transport-Security, X-Content-Type-Options, X-Frame-Options, Referrer-Policy, '
            'Permissions-Policy, or Content-Security-Policy. CORSMiddleware uses allow_methods=["*"] and '
            'allow_headers=["*"] (allow_credentials is safely False).'
        ),
        'scenario': (
            'Missing framing/MIME/CSP headers reduce browser-level defense-in-depth against clickjacking, MIME '
            'sniffing, and script injection across the hosted /app/ web UI.'
        ),
        'impact': 'Weakened browser security posture and higher likelihood of successful client-side attacks.',
        'fix': (
            'Add Starlette middleware attaching HSTS, X-Content-Type-Options: nosniff, X-Frame-Options: DENY, '
            'Referrer-Policy: strict-origin-when-cross-origin, and a restrictive CSP. Restrict CORS methods/headers '
            'explicitly to GET, POST, PUT, PATCH, DELETE, OPTIONS and Authorization, Content-Type, X-Synapse-Companion-Token.'
        ),
    },
    {
        'id': 'SEC-008',
        'severity': 'Medium',
        'type': 'Unpinned Dependencies & Unused Legacy Security Packages',
        'cwe': 'CWE-1104 / CWE-1395',
        'file': 'backend/requirements.txt:1-11',
        'endpoint': 'Backend Supply Chain',
        'description': (
            'All Python packages use open-ended >= version floors with no lockfile or hashes. passlib[bcrypt] and '
            'python-jose[cryptography] are listed as dependencies despite zero imports in backend/*.py; passlib is '
            'unmaintained and older python-jose releases carry known CVEs (e.g., CVE-2024-33663, CVE-2024-33664).'
        ),
        'scenario': (
            'Builds are non-reproducible and may pull incompatible or vulnerable package releases automatically. '
            'Shipping unused crypto/auth libraries unnecessarily expands the attack surface.'
        ),
        'impact': 'Supply-chain drift, potential known-CVE exposure, and larger container/deployment footprint.',
        'fix': (
            'Remove unused passlib[bcrypt] and python-jose[cryptography]. Pin exact tested versions with hashes '
            'via pip-compile/uv.lock and run pip-audit/Trivy in CI.'
        ),
    },
    {
        'id': 'SEC-009',
        'severity': 'Medium',
        'type': 'Missing Input Size Limits on Pydantic Request Schemas',
        'cwe': 'CWE-20 / CWE-400',
        'file': 'backend/app.py:73-114',
        'endpoint': 'All POST/PATCH/PUT API endpoints',
        'description': (
            'Request schemas accept unbounded strings (question, synthesis, password, full_name, email) and untyped '
            'arbitrary dicts (r1, r2, scores).'
        ),
        'scenario': (
            'Submitting multi-megabyte questions, deeply nested score JSON, or oversized passwords increases '
            'memory, database disk consumption, LLM token billing, and PBKDF2 hashing CPU load.'
        ),
        'impact': 'Application-layer resource exhaustion / denial of service and inflated cloud inference costs.',
        'fix': (
            'Enforce Field(min_length=..., max_length=...) bounds (e.g., question <= 4000 chars, full_name <= 100, '
            'password 8..128, email <= 254, synthesis <= 20000) and strongly type r1, r2, and scores.'
        ),
    },
    {
        'id': 'SEC-010',
        'severity': 'Medium',
        'type': 'Missing Email Validation on Register, Account Enumeration & Header Hygiene',
        'cwe': 'CWE-20 / CWE-204 / CWE-93',
        'file': 'backend/app.py:307, 321, 341-347, 643; backend/notify_service.py:30',
        'endpoint': '/api/auth/register, /api/auth/request-otp, /api/notifications/preferences',
        'description': (
            'POST /api/auth/register performs no email syntax validation at all. Duplicate registration returns a '
            'distinct error confirming account existence. notify_debate_completion embeds motion[:40] directly in '
            'the SMTP Subject header without explicitly stripping CR/LF characters.'
        ),
        'scenario': (
            'Invalid email strings can be stored in the users table. Attackers can enumerate registered emails via '
            'register responses. Unsanitized line breaks in subject fields should be stripped defensively.'
        ),
        'impact': 'Data quality degradation, user email enumeration, and email header robustness concerns.',
        'fix': (
            'Use Pydantic EmailStr across all email fields, return generic responses on registration/OTP checks where '
            'feasible, and strip CR/LF characters from email Subject values before building MIME headers.'
        ),
    },
    {
        'id': 'SEC-011',
        'severity': 'Medium',
        'type': 'Client-Side Trust & Missing Integrity Checks on Debate Save',
        'cwe': 'CWE-602 / CWE-20',
        'file': 'backend/app.py:513-549',
        'endpoint': 'POST /api/debate/save',
        'description': (
            'When history_id is omitted, save_debate accepts arbitrary client-supplied mode, debate_mode, r1, r2, '
            'scores, winner, synthesis, and unused user_email and writes them directly to the database.'
        ),
        'scenario': (
            'A user can insert fabricated debate scores, non-existent engine names, or oversized JSON blobs, '
            'corrupting their own analytics metrics and database storage.'
        ),
        'impact': 'Corrupted analytics/leaderboard integrity and unnecessary database storage growth.',
        'fix': (
            'Require history_id referencing a server-generated DebateRecord owned by auth.user.id, or strictly '
            'validate mode against MODEL_CONFIG keys, score numeric bounds (1..10), and remove unused user_email.'
        ),
    },
    {
        'id': 'SEC-012',
        'severity': 'Low',
        'type': 'Blocking Synchronous Network I/O Inside Async FastAPI Route',
        'cwe': 'CWE-400',
        'file': 'backend/app.py:426-491; backend/debate_engine.py:106; backend/notify_service.py:42',
        'endpoint': 'POST /api/debate/run',
        'description': (
            'run_debate is declared async def, yet Groq SDK chat.completions.create, smtplib.SMTP, and urllib '
            'calls run synchronously on the event loop thread.'
        ),
        'scenario': (
            'Concurrent Groq debates or slow SMTP servers block the single uvicorn worker event loop, stalling '
            'unrelated endpoints such as /health and /api/auth/me.'
        ),
        'impact': 'Severe latency spikes and failed Render health checks under moderate concurrency.',
        'fix': (
            'Use AsyncGroq or run synchronous SDK/SMTP/urllib calls via asyncio.to_thread() or background tasks.'
        ),
    },
    {
        'id': 'SEC-013',
        'severity': 'Low',
        'type': 'Legacy SHA-256 Password Verification Path & Sentinel Value',
        'cwe': 'CWE-328',
        'file': 'backend/database.py:64-75; backend/app.py:331',
        'endpoint': 'POST /api/auth/login, POST /api/auth/verify-otp',
        'description': (
            'Primary hashing is strong PBKDF2-SHA256 (310,000 iterations) with automatic migration, which is good. '
            'However, the legacy single-round salt:sha256 fallback stays enabled indefinitely, and OTP users store '
            'the literal string "OTP_VERIFIED_USER" in hashed_password.'
        ),
        'scenario': (
            'Unmigrated legacy hashes remain weaker against offline cracking if the database is leaked. Sentinel '
            'strings in password columns are less explicit than a nullable password_hash or auth_provider column.'
        ),
        'impact': 'Marginal offline cracking risk for unmigrated accounts; minor maintainability debt.',
        'fix': (
            'Set a sunset date to remove legacy SHA-256 verification once accounts migrate, and consider making '
            'hashed_password nullable or storing an explicit auth_provider field.'
        ),
    },
    {
        'id': 'SEC-014',
        'severity': 'Low',
        'type': 'Dev Reload Default & Import-Time Side Effects',
        'cwe': 'CWE-489',
        'file': 'backend/app.py:63, 71, 705',
        'endpoint': 'Backend Startup',
        'description': (
            '__main__ launches uvicorn with reload=True unconditionally. init_db() runs at module import time '
            'and StaticFiles uses a relative "../frontend" path coupled to working directory.'
        ),
        'scenario': (
            'Accidentally invoking python app.py in a production container enables auto-reload overhead and file '
            'watching. Importing app from another directory crashes at startup.'
        ),
        'impact': 'Deployment fragility and unintended development behavior if invoked directly.',
        'fix': (
            'Gate reload behind an environment variable (default False), move init_db() into FastAPI lifespan, '
            'and resolve frontend directory relative to Path(__file__).resolve().parent.parent / "frontend".'
        ),
    },
    {
        'id': 'SEC-015',
        'severity': 'Low',
        'type': 'Android Dev Flavor Cleartext Flag & Placeholder Prod URL',
        'cwe': 'CWE-319',
        'file': 'android/app/build.gradle.kts:42, 56',
        'endpoint': 'Android Client',
        'description': (
            'The dev flavor sets usesCleartextTraffic="true" (useful for local emulator debugging). The prod flavor '
            'properly disables cleartext traffic and requires HTTPS, though its fallback URL is https://api.synapse.invalid/.'
        ),
        'scenario': (
            'If a dev APK were distributed externally pointing at an http:// endpoint, traffic and bearer tokens '
            'would travel unencrypted.'
        ),
        'impact': 'Low risk when dev builds stay internal; misconfigured prod builds fail safely against .invalid.',
        'fix': (
            'Use a network_security_config restricting cleartext strictly to 10.0.2.2/localhost in dev builds, and '
            'fail prod builds explicitly if productionBackendUrl is not supplied.'
        ),
    },
    {
        'id': 'SEC-016',
        'severity': 'Low',
        'type': 'Documentation Drift vs Active Model Configuration & Email Echo',
        'cwe': 'CWE-200',
        'file': 'README.md:7-9; backend/debate_engine.py:17-30; backend/app.py:316',
        'endpoint': 'POST /api/auth/request-otp, Docs',
        'description': (
            'README documents llama-3.1-8b-instant, qwen-2.5-32b, and gemma2-9b-it while MODEL_CONFIG uses '
            'openai/gpt-oss-20b, qwen/qwen3.8-27b, allam-2-7b, and openai/gpt-oss-120b. request-otp echoes '
            'the raw target email in the response message.'
        ),
        'scenario': (
            'Minor operational confusion when auditing deployed models and potential email-echo reflection in logs.'
        ),
        'impact': 'Informational / minor compliance hygiene.',
        'fix': (
            'Align README model names with MODEL_CONFIG and return a generic confirmation message on request-otp.'
        ),
    },
]

DEPENDENCIES = [
    ('backend/requirements.txt', 'fastapi', '>=0.110.0', 'Unpinned', 'Medium', 'Runtime API framework — pin exact tested version + hash'),
    ('backend/requirements.txt', 'uvicorn', '>=0.28.0', 'Unpinned', 'Low', 'ASGI server — pin exact version'),
    ('backend/requirements.txt', 'pydantic', '>=2.6.0', 'Unpinned', 'Low', 'Schema validation — pin exact version; add Field bounds'),
    ('backend/requirements.txt', 'python-dotenv', '>=1.0.1', 'Unpinned', 'Low', 'Env loader — pin exact version'),
    ('backend/requirements.txt', 'groq', '>=0.5.0', 'Unpinned', 'Low', 'LLM client SDK — pin exact version'),
    ('backend/requirements.txt', 'ollama', '>=0.1.7', 'Unpinned', 'Low', 'Local LLM client — pin exact version'),
    ('backend/requirements.txt', 'sqlalchemy', '>=2.0.28', 'Unpinned', 'Low', 'ORM (parameterized queries) — pin exact version'),
    ('backend/requirements.txt', 'psycopg[binary]', '>=3.2.3', 'Unpinned', 'Low', 'PostgreSQL driver — pin exact version'),
    ('backend/requirements.txt', 'passlib[bcrypt]', '>=1.7.4', 'Unused / Unmaintained', 'Medium', 'Not imported anywhere in backend; remove to reduce risk'),
    ('backend/requirements.txt', 'python-jose[cryptography]', '>=3.3.0', 'Unused / Known CVEs in old versions', 'Medium', 'Not imported anywhere in backend; older versions affected by CVE-2024-33663/33664 — remove'),
    ('backend/requirements.txt', 'python-multipart', '>=0.0.9', 'Unpinned / Check CVEs', 'Medium', 'Older versions affected by DoS CVEs; pin latest patched >=0.0.18 and remove if no form uploads'),
    ('android/app/build.gradle.kts', 'retrofit2:retrofit', '2.11.0', 'Pinned', 'Info', 'HTTP client wrapper — keep updated'),
    ('android/app/build.gradle.kts', 'okhttp3:okhttp', '4.12.0', 'Pinned', 'Info', 'TLS/HTTP transport — keep updated'),
    ('android/app/build.gradle.kts', 'converter-gson', '2.11.0', 'Pinned', 'Info', 'JSON serializer — keep updated'),
    ('android/app/build.gradle.kts', 'compose-bom', '2024.12.01', 'Pinned', 'Info', 'UI toolkit BOM — review periodic updates'),
]


def _severity_counts() -> dict[str, int]:
    counts = {'Critical': 0, 'High': 0, 'Medium': 0, 'Low': 0}
    for f in FINDINGS:
        counts[f['severity']] += 1
    return counts


def _security_score(counts: dict[str, int]) -> int:
    # Transparent deduction formula: Crit=-20, High=-8, Med=-3, Low=-1 (bounded 0..100)
    deduction = counts['Critical'] * 20 + counts['High'] * 8 + counts['Medium'] * 3 + counts['Low'] * 1
    return max(0, min(100, 100 - deduction))


def generate_reports() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    stack = detect_stack(ROOT)
    counts = _severity_counts()
    score = _security_score(counts)
    now_str = datetime.now(timezone.utc).strftime('%Y-%m-%d %H:%M UTC')

    # --- security-review.md ---
    sr_lines = [
        '# SYNAPSE Security Assessment Report',
        '',
        f'**Assessment Date:** {now_str}',
        f'**Target Application:** SYNAPSE Multi-LLM Debate & Answer Synthesis Platform',
        f'**Detected Stack:** {", ".join(stack["languages"])} | Frameworks: {", ".join(stack["frameworks"])}',
        f'**Overall Security Score:** **{score}/100**',
        '',
        '## Phase 1 — Backend Inventory Summary',
        '',
        '| Attribute | Observed Value |',
        '|---|---|',
        '| Language | Python 3.10+ (Backend), JavaScript (Web Frontend), Kotlin (Android) |',
        '| Framework | FastAPI (`backend/app.py`, version `2.2.0`) |',
        '| API Architecture | REST JSON API + Static SPA served at `/app/` |',
        '| Authentication | Email OTP (Resend) + Password login issuing opaque revocable Bearer tokens (`secrets.token_urlsafe(32)`, SHA-256 hashed in DB) |',
        '| Authorization Model | Per-user ownership scoping (`user_id == auth.user.id`); loopback + Origin + pairing token for Ollama Local |',
        '| Database / ORM | SQLite (local default) / PostgreSQL (Neon, `sslmode=require`) via SQLAlchemy ORM |',
        '| API Documentation | FastAPI default OpenAPI (`/docs`, `/openapi.json`, `/redoc`) |',
        '| Middleware | `CORSMiddleware` (configured origins, `allow_credentials=False`) |',
        '| File Uploads | None present |',
        '| Session Handling | DB-backed `auth_sessions` table, 30-day expiry, revocable on `/api/auth/logout`; Android encrypts in KeyStore AES-256-GCM |',
        '| Third-Party Integrations | Groq Cloud API, Ollama (loopback), Resend API (OTP), SMTP (completion email), Fast2SMS DLT (SMS) |',
        '',
        '## Positive Security Controls Verified',
        '',
        '- Parameterized SQLAlchemy ORM queries throughout (no SQL injection found).',
        '- Strong password hashing (`pbkdf2_sha256`, 310,000 iterations, random 16-byte salt, `hmac.compare_digest`).',
        '- Opaque session tokens stored only as SHA-256 hashes and properly revoked on logout.',
        '- Proper ownership checks on history, saved debates, analytics, notifications, and preferences (no IDOR found).',
        '- Strict loopback + Origin + pairing-token + no-proxy isolation on Ollama companion routes.',
        '- No hardcoded production API keys or database credentials in tracked repository files.',
        '- Android production flavor disables cleartext traffic, enforces HTTPS, excludes backups, and encrypts sessions via AndroidKeyStore AES-256-GCM.',
        '- No backend file upload endpoints, `eval`/`exec`, `pickle`, `yaml.load`, or `subprocess` calls.',
        '',
        '## Phase 2 — API Endpoint Inventory',
        '',
        '| Endpoint | Method | Auth Required | Expected Role | File Path |',
        '|---|---|---|---|---|',
    ]
    for ep, method, auth, role, path, _ in ENDPOINTS:
        sr_lines.append(f'| `{ep}` | `{method}` | {auth} | {role} | `{path}` |')

    sr_lines += ['', '## Phase 3 — Detailed Security Findings (SAST)', '']
    for f in FINDINGS:
        sr_lines += [
            f'### {f["id"]}: {f["type"]}',
            '',
            f'- **Severity:** {f["severity"]}',
            f'- **CWE:** {f["cwe"]}',
            f'- **File Path:** `{f["file"]}`',
            f'- **Endpoint:** `{f["endpoint"]}`',
            f'- **Description:** {f["description"]}',
            f'- **Exploitation Scenario (Conceptual):** {f["scenario"]}',
            f'- **Impact:** {f["impact"]}',
            f'- **Recommended Fix:** {f["fix"]}',
            '',
        ]

    sr_lines += [
        '## Phase 4 — DAST / Live Verification',
        '',
        'Run the non-destructive read-only verifier against any running local or staging environment:',
        '',
        '```bash',
        'python security/safe_dast_check.py --base-url http://127.0.0.1:8000',
        '```',
        '',
        'No destructive, brute-force, or injection payloads are executed by the automated verifier.',
        '',
        '## Phase 5 — Dependency Scanning',
        '',
        'See `dependency-report.md` for full manifest review. Note: `semgrep`, `trivy`, and `gitleaks` are not installed on the local Windows host and are configured to run automatically in `.github/workflows/security-review.yml`.',
        '',
    ]
    (OUT_DIR / 'security-review.md').write_text('\n'.join(sr_lines), encoding='utf-8')

    # --- executive-summary.md ---
    exec_lines = [
        '# Executive Summary',
        '',
        f'**Date:** {now_str}',
        f'**Application:** SYNAPSE (FastAPI + Web Frontend + Android Compose)',
        '',
        '## Total Findings',
        '',
        f'- **Critical:** {counts["Critical"]}',
        f'- **High:** {counts["High"]}',
        f'- **Medium:** {counts["Medium"]}',
        f'- **Low:** {counts["Low"]}',
        f'- **Total:** {len(FINDINGS)}',
        '',
        '## Most Critical Risks',
        '',
        '1. **SEC-001 (High):** `POST /api/debate/run` allows unauthenticated callers to execute costly multi-LLM debates and trigger outbound email/SMS notifications to arbitrary recipients.',
        '2. **SEC-002 (High):** Missing rate limiting and brute-force protection across authentication, OTP, and debate endpoints.',
        '3. **SEC-003 (High):** Unescaped `innerHTML` rendering in `frontend/js/app.js` exposes the web app (and `localStorage` session token) to DOM/Stored XSS.',
        '',
        '## Overall Security Score',
        '',
        f'**{score} / 100**',
        '',
        '*(Scoring formula: starts at 100; deductions: Critical = -20, High = -8, Medium = -3, Low = -1. Strong baseline controls verified in SQLAlchemy parameterization, PBKDF2-SHA256 hashing, hashed revocable sessions, ownership scoping, Ollama loopback isolation, and Android KeyStore encryption.)*',
        '',
        '## Top 30-Day Remediation Priorities',
        '',
        '1. Require authentication on `POST /api/debate/run` (Cloud mode) and restrict notifications strictly to the authenticated user’s verified email.',
        '2. Add rate limiting across `/api/auth/*` and `/api/debate/run`, and harden `OTP_STORE` with `hmac.compare_digest` + TTL storage.',
        '3. Replace `innerHTML` string interpolation in `frontend/js/app.js` with `textContent` / DOM APIs, add security headers middleware (including CSP), and clear local debate cache on logout.',
        '4. Remove unused `passlib[bcrypt]` and `python-jose[cryptography]`, pin `backend/requirements.txt`, enforce Pydantic `max_length` constraints, and return sanitized HTTP 500 responses.',
        '',
    ]
    (OUT_DIR / 'executive-summary.md').write_text('\n'.join(exec_lines), encoding='utf-8')

    # --- dependency-report.md ---
    dep_lines = [
        '# Dependency & Supply-Chain Report',
        '',
        f'**Date:** {now_str}',
        '',
        '## Local Scanner Availability',
        '',
        '| Scanner | Local Status | CI Workflow Status |',
        '|---|---|---|',
        '| Semgrep | Not installed locally | Configured in `.github/workflows/security-review.yml` |',
        '| Trivy | Not installed locally | Configured in `.github/workflows/security-review.yml` |',
        '| Gitleaks | Not installed locally | Configured in `.github/workflows/security-review.yml` |',
        '| Dependency Review / pip-audit | Not installed locally | Configured in `.github/workflows/security-review.yml` |',
        '| Custom Secret Regex Scan | Executed locally — **0 real secrets found** | Enabled |',
        '',
        '## Manifest Inventory & Review',
        '',
        '| Manifest | Package | Constraint | Pinning / Status | Risk | Recommendation |',
        '|---|---|---|---|---|---|',
    ]
    for manifest, pkg, ver, status, risk, rec in DEPENDENCIES:
        dep_lines.append(f'| `{manifest}` | `{pkg}` | `{ver}` | {status} | {risk} | {rec} |')

    dep_lines += [
        '',
        '## Key Actions',
        '',
        '1. **Remove unused dependencies** from `backend/requirements.txt`: `passlib[bcrypt]` and `python-jose[cryptography]` (neither is imported anywhere in `backend/`).',
        '2. **Review `python-multipart`**: remove if no form/file uploads are used, or pin a patched release (`>=0.0.18`).',
        '3. **Generate a lockfile** with exact versions and hashes so production builds on Render are reproducible.',
        '',
    ]
    (OUT_DIR / 'dependency-report.md').write_text('\n'.join(dep_lines), encoding='utf-8')

    # --- Excel Workbooks (4 required sheets in BOTH endpoint-inventory.xlsx & findings.xlsx) ---
    findings_rows = [
        [
            f['id'],
            f['severity'],
            f['type'],
            f['cwe'],
            f['file'],
            f['endpoint'],
            f['description'],
            f['scenario'],
            f['impact'],
            f['fix'],
        ]
        for f in FINDINGS
    ]
    endpoint_rows = [
        [ep, method, auth, role, path, notes]
        for ep, method, auth, role, path, notes in ENDPOINTS
    ]
    dep_rows = [list(row) for row in DEPENDENCIES]
    risk_rows = [
        ['Critical', counts['Critical'], 20, counts['Critical'] * 20, 'Blocks CI release gate'],
        ['High', counts['High'], 8, counts['High'] * 8, 'Fix immediately before production exposure'],
        ['Medium', counts['Medium'], 3, counts['Medium'] * 3, 'Remediate in next sprint'],
        ['Low', counts['Low'], 1, counts['Low'] * 1, 'Harden continuously'],
        ['Total Findings', len(FINDINGS), '-', 100 - score, f'Overall Score: {score}/100'],
        ['', '', '', '', ''],
        ['Detected Languages', ', '.join(stack['languages']), '', '', ''],
        ['Detected Frameworks', ', '.join(stack['frameworks']), '', '', ''],
        ['Total API Endpoints', len(ENDPOINTS), '', '', 'Includes /health and /app/* static mount'],
        ['Assessment Timestamp (UTC)', now_str, '', '', ''],
    ]

    sheets = [
        SheetSpec(
            name='Security Findings',
            headers=[
                'ID', 'Severity', 'Vulnerability Type', 'CWE', 'File Path',
                'Endpoint', 'Description', 'Exploitation Scenario', 'Impact', 'Recommended Fix',
            ],
            rows=findings_rows,
            col_widths=[10, 10, 34, 15, 34, 28, 48, 46, 38, 48],
            status_cols=(1,),
        ),
        SheetSpec(
            name='Endpoint Inventory',
            headers=['Endpoint', 'HTTP Method', 'Authentication Required', 'Expected Roles', 'Controller/File Path', 'Notes'],
            rows=endpoint_rows,
            col_widths=[34, 14, 28, 24, 24, 48],
        ),
        SheetSpec(
            name='Dependency Vulnerabilities',
            headers=['Manifest', 'Package', 'Version / Constraint', 'Status', 'Risk', 'Notes / Recommendation'],
            rows=dep_rows,
            col_widths=[28, 24, 18, 24, 12, 52],
            status_cols=(4,),
        ),
        SheetSpec(
            name='Risk Summary',
            headers=['Category / Severity', 'Count / Value', 'Weight', 'Deduction', 'Guidance'],
            rows=risk_rows,
            col_widths=[26, 22, 10, 12, 46],
            status_cols=(0,),
        ),
    ]

    write_workbook(OUT_DIR / 'findings.xlsx', sheets)
    write_workbook(OUT_DIR / 'endpoint-inventory.xlsx', sheets)
    print(f'[OK] Generated all security reports in {OUT_DIR} | score={score}/100 | findings={counts}')


if __name__ == '__main__':
    generate_reports()

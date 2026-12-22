# Security Assessment Tooling & Setup

Framework-agnostic DevSecOps helper scripts for automated backend discovery, SAST/dependency reporting, and safe non-destructive API verification.

## Scripts

- `detect_stack.py` — Auto-detects Python (FastAPI/Django/Flask), Node (Express/NestJS), Java/Kotlin (Spring Boot/Android), Go, Ruby on Rails, PHP/Laravel, and ASP.NET.
- `safe_dast_check.py` — Read-only HTTP posture check (auth enforcement, invalid token rejection, security headers, CORS reflection check, secret leak check). Performs zero destructive or injection tests.
- `generate_security_reports.py` — Generates `Vulnerability Test Results/` Markdown reports and 4-sheet `.xlsx` workbooks (`endpoint-inventory.xlsx`, `findings.xlsx`).

## Usage

```bash
python security/detect_stack.py .
python security/generate_security_reports.py
python security/safe_dast_check.py --base-url http://127.0.0.1:8000
```

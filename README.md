# SYNAPSE: Multi-LLM Debate & Answer Synthesis Platform

SYNAPSE is a local-first, multi-agent AI framework designed to overcome single-model cognitive bias. It coordinates independent language models in structured adversarial rounds to stress-test claims, challenge reasoning fallacies, and synthesize high-veracity solutions.

## Architecture

* **Agent Alpha (Logic & Structure):** Meta Llama 3 (Cloud: `llama-3.1-8b-instant`, Local: `llama3.2:3b`)
* **Agent Beta (Analysis & Precision):** Alibaba Qwen 2.5 (Cloud: `qwen-2.5-32b`, Local: `qwen2.5:3b`)
* **Agent Gamma (Perspective & Dialectics):** Google Gemma 2 (Cloud: `gemma2-9b-it`, Local: `gemma2:2b`)
* **Impartial Judge & Synthesizer:** Evaluates arguments on factual veracity, clarity, depth, and originality.

## Privacy & Zero-Data-Leak Mode

SYNAPSE features a dual-engine architecture:
* **Cloud Mode (Groq):** Real-time, ultra-low-latency inference via Groq API.
* **Laptop Web Local Mode (Ollama):** Inference uses the existing Ollama installation through a loopback-only local backend. Local mode does not silently fall back to Groq and does not send completion email; account and backend features may still use the configured local backend/database.

## Setup & Local Installation

### Android app
Open the `android` directory in Android Studio and run the `app` configuration. The app uses the existing FastAPI backend; for an Android emulator, start it from `backend` with:

```bash
python -m uvicorn app:app --host 0.0.0.0 --port 8000
```

The emulator connects through `https://synapse-ql9r.onrender.com` (configured in `android/app/build.gradle.kts`). For a physical device, keep `API_BASE_URL` set to the deployed backend URL. Android is restricted to Groq Cloud and does not use or require the Ollama companion. Quick, Standard, and Deep adjust response guidance and generation budgets. Responses are shown after the complete debate returns; the app does not stream partial model output.

### Host SYNAPSE on Render with Neon PostgreSQL

The repository includes a Render Blueprint in `render.yaml`. It deploys the FastAPI backend and serves the web UI at `/app/` on the same HTTPS origin. The Android app uses that same backend API.

1. Push this repository to GitHub and connect it to Render using **New → Blueprint**. Review the `synapse-api` service and deploy it. Render will prompt for `DATABASE_URL`, `GROQ_API_KEY`, `RESEND_API_KEY`, `SMTP_EMAIL`, and `SMTP_PASSWORD`.
2. Create a Neon PostgreSQL database and paste its pooled or direct connection string into Render's `DATABASE_URL` secret. The backend normalizes `postgres://`/`postgresql://` URLs to the psycopg driver and requires TLS by default. Keep the URL secret.
3. Add the Groq API key in Render's environment settings as `GROQ_API_KEY`. The key is required for cloud debates and must never be embedded in Android or frontend files.
4. For OTP signup/login, add a Resend API key as `RESEND_API_KEY`. The Blueprint defaults `RESEND_FROM_EMAIL` to `onboarding@resend.dev`, which Resend allows only for sending to the email address associated with your Resend account. To send OTPs to other users, verify a domain with Resend and set `RESEND_FROM_EMAIL` to a sender on that domain (for example, `SYNAPSE Auth <auth@your-verified-domain.com>`). Debate-completion email notifications still use SMTP, so configure `SMTP_EMAIL` and `SMTP_PASSWORD` if you want those notifications. Values in your local `backend/.env` are not copied to Render; configure production secrets in Render's environment settings.
5. After Render reports the service healthy, open `https://synapse-ql9r.onrender.com/app/`. The web UI defaults to its own origin for API calls. If you host the static frontend on GitHub Pages or another origin, set `API_BASE_URL` in `frontend/js/config.js` to the deployed backend URL, then set `SYNAPSE_CORS_ALLOWED_ORIGINS` on the backend to the exact HTTPS frontend origin.
6. Build an Android APK pointed at the actual Render service URL (include the trailing slash):

   ```powershell
   cd android
   .\gradlew.bat :app:assembleProdRelease "-PproductionBackendUrl=https://synapse-ql9r.onrender.com/"
   ```

   The release output is `android/app/build/outputs/apk/prod/release/app-prod-release-unsigned.apk`. Configure a private release keystore before distribution; never commit signing keys or passwords.

`backend/.env.example` lists supported backend variables without real credentials. A local `backend/.env` is ignored by Git. Never put provider keys in frontend or Android files, commit them to Git, or share them in chat.

**Deployment limitations:** Render's free web service may sleep when idle, so the first request can be delayed. OTP challenges are held in process memory and are lost on service restart; run a single backend instance and avoid restarts during a five-minute OTP flow. The database starts empty; the app creates schema but does not migrate local SQLite user/debate data to Neon. The hosted Ollama companion is disabled because it cannot access your laptop's Ollama service. Configure persistent backups for the Neon database before production use.

### Optional laptop web Ollama companion

The existing laptop web app can use Ollama without installing another model runtime or a second Ollama daemon. Start the FastAPI backend on the laptop, open the deployed web UI (for example `https://synapse-ql9r.onrender.com/app/`), select Ollama Local, and use **Check local connection** or start a local debate.

- The companion bridge is activated only for an explicit status check or local debate; it performs no background polling or inference.
- It reuses the configured `OLLAMA_HOST` (default `http://localhost:11434`) and the existing model files. Missing models are reported and are never downloaded by SYNAPSE.
- Ollama must stay on loopback; companion pairing/status/inference endpoints reject non-loopback clients and unconfigured origins. Ollama requests use a no-proxy HTTP client, so system HTTP proxy settings cannot forward local prompts. Do not bind port `11434` to a LAN/Internet interface. The FastAPI Cloud API may be separately exposed for Android, but doing so does not make laptop-local inference available to remote clients.
- Browser pairing is limited to configured local origins and issues an in-memory token that expires after 10 minutes. Set `SYNAPSE_OLLAMA_ALLOWED_ORIGINS` to a comma-separated list of exact local origins if the web UI uses a different local port. Direct `file://` access is not supported for companion calls.
- Ollama models default to a 2-minute keep-alive (`OLLAMA_KEEP_ALIVE=2m`); requests time out after 600 seconds by default (`OLLAMA_TIMEOUT_SECONDS=600`). The companion never starts or stops an Ollama daemon it does not own. Set `SYNAPSE_OLLAMA_COMPANION_ENABLED=false` to disable the local bridge.
- Local debate agents receive arithmetic-checking guidance and the judge gets a larger context window to reduce truncation. These small models can still make mistakes; independently verify important calculations.
- This loopback boundary protects against LAN access, not malicious software or untrusted processes running as the same laptop user. Local inference avoids Groq, but an explicitly configured remote database or other account integrations can still have their own network traffic.

### 1. Prerequisites
* Python 3.10+
* Ollama runtime (`https://ollama.com`)

### 2. Configure SMS notifications with Fast2SMS
Sign-in OTPs are sent by email using the SMTP settings. Fast2SMS is used only for optional debate-completion SMS notifications. Add these values to `backend/.env`:

```env
FAST2SMS_API_KEY=your_fast2sms_api_key
FAST2SMS_DLT_SENDER_ID=your_approved_sender_id
FAST2SMS_DLT_MESSAGE_ID=your_approved_dlt_message_id
```

Configure an approved DLT notification template with two variables, in order: debate motion, then synthesized answer. Set `FAST2SMS_DLT_SENDER_ID` and the numeric `FAST2SMS_DLT_MESSAGE_ID` alongside `FAST2SMS_API_KEY`. Phone numbers for notifications must be Indian mobile numbers; the backend accepts a 10-digit number or the `+91` prefix. The current website sends completion notifications by email; it does not yet expose phone-number/SMS settings.

### 3. Download Recommended 16 GB RAM Local Models
```bash
ollama pull llama3.2:3b
ollama pull qwen2.5:3b
ollama pull gemma2:2b
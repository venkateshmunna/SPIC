# SYNAPSE Android

Native Android app built with Kotlin, Jetpack Compose, Navigation Compose, Retrofit, and MVVM.

## Open and run

Open this `android` directory in Android Studio and run `app` with the `devDebug` build variant. The default emulator backend URL is `https://synapse-ql9r.onrender.com/`.

Development and production backend URLs are separate and can be configured without committing them:

- Gradle: `gradlew.bat :app:assembleDevDebug -PdevelopmentBackendUrl=https://synapse-ql9r.onrender.com/` or `gradlew.bat :app:assembleProdRelease -PproductionBackendUrl=https://synapse-ql9r.onrender.com/`
- Environment: set `SYNAPSE_DEV_API_BASE_URL` or `SYNAPSE_PROD_API_BASE_URL` before invoking Gradle.
- Local only: add `synapse.development.backend.url=...` and/or `synapse.production.backend.url=...` to `android/local.properties`.

Gradle checks the URLs use HTTP or HTTPS and exposes the selected URL as a build config value. The production variant deliberately defaults to the reserved `.invalid` domain so it cannot silently send credentials or prompts to an unconfigured endpoint. No API credentials are stored in the Android project.
For a physical device, use a backend host reachable from that device instead of the Android emulator-only `10.0.2.2` address.

For production, deploy the backend first and configure `GROQ_API_KEY` and a persistent PostgreSQL `DATABASE_URL` in the hosting provider's secret settings. Then build with the deployed HTTPS address:

```powershell
.\gradlew.bat :app:assembleProdRelease "-PproductionBackendUrl=https://synapse-ql9r.onrender.com/"
```

Do not put Groq, SMTP, SMS, or database credentials in this Android project. The Android client only needs the public HTTPS backend URL. See the repository's [Render + Neon deployment guide](../README.md#host-synapse-on-render-with-neon-postgresql).

## Structure

- `app/src/main/java/com/synapse/app/core/error`: shared user-facing error types and mapping.
- `app/src/main/java/com/synapse/app/data/remote`: Retrofit API, DTOs, and network client.
- `app/src/main/java/com/synapse/app/data/repository`: repository contract and API-to-domain mapping.
- `app/src/main/java/com/synapse/app/data/SynapseApplication.kt`: application-scoped dependency container.
- `app/src/main/java/com/synapse/app/viewmodel`: UI state, events, and ViewModel.
- `app/src/main/java/com/synapse/app/ui`: Compose screens and Navigation Compose host.

## Account and workspace features

- Login, registration, and OTP verification use the FastAPI authentication routes. Server-issued revocable bearer tokens and profile details are encrypted on device with AES-GCM and an Android Keystore key. Passwords and OTP codes are not persisted. Logout clears local session data and requests server-side revocation; if the server is unreachable, the app still clears the local session and reports that remote revocation could not be confirmed.
- Profile read and name updates use the authenticated profile endpoints. Sessions expire after 30 days; there is no refresh-token endpoint, so an expired session requires signing in again.
- Authenticated debate runs are stored by the backend and appear in account-scoped history. A user can save or unsave owned debates, view account analytics, and review in-app notifications and actual email-delivery status.
- Notification preferences are stored with the account. A completion email is requested only when enabled; the backend reports `sent`, `failed`, or `not_requested`.
- Android inference is Groq Cloud only and sends requests to its configured FastAPI backend. It does not expose Ollama mode or the web application's local model comparison. Ollama Local remains available only in the laptop web application.
- Model Hub displays the Groq model assignments returned by the backend catalogue. The Android app never contains a Groq API key; credentials remain on the configured backend.
- Explore uses starter prompts, while Settings persists the selected Forest, Midnight, Ocean, or Sand color theme and System Sans, Serif, or Monospace font locally. About describes the app and its configured backend.
- Feature screens display backend errors and empty states instead of fabricated account records, model availability, scores, or notifications. Account-scoped features require a valid sign-in.

The Android client uses the authenticated workspace endpoints in `backend/app.py`; the approved backend implementation adds session and notification tables and migrates debate records to retain the debate mode and Judge winner. No provider API keys are sent to or stored in the Android app.

## Release artifacts

`:app:assembleDevDebug` creates `app/build/outputs/apk/dev/debug/app-dev-debug.apk`, signed with the local Android debug key. `:app:assembleProdRelease` creates `app/build/outputs/apk/prod/release/app-prod-release-unsigned.apk`. The production APK is unsigned and uses the safe `.invalid` backend default unless `productionBackendUrl` or `SYNAPSE_PROD_API_BASE_URL` is configured. It is not ready to install or publish until a real HTTPS backend URL and a release signing configuration are supplied. Keep signing keys and passwords outside source control.

## Optional laptop Ollama companion

The laptop web app can use the existing Ollama installation through the local FastAPI backend. Run the backend on the laptop, then open the deployed web UI (for example `https://synapse-ql9r.onrender.com/app/`). Android does not connect to this companion.

- The bridge is activated only for an explicit local status check or Ollama debate. It does not run a background poller, start another Ollama daemon, or stop the user's Ollama process.
- It checks the configured model list via Ollama's local tags API. Missing models are reported; SYNAPSE never downloads them automatically.
- Ollama access is restricted to loopback and to configured page origins. The browser obtains a short-lived in-memory pairing token (10 minutes) before checking status or starting inference. Serve the web UI from a configured local origin; opening the HTML directly as `file://` is not supported for companion access.
- Local mode is never silently switched to Groq and does not send completion email. Ollama receives inference traffic over loopback HTTP; this protects it from LAN/Internet access, but does not defend against another untrusted process running under the same laptop user.
- Model keep-alive defaults to two minutes (`OLLAMA_KEEP_ALIVE=2m`). The Ollama daemon remains under the user's control. `OLLAMA_TIMEOUT_SECONDS` defaults to 600 seconds. To disable the local bridge, set `SYNAPSE_OLLAMA_COMPANION_ENABLED=false`.
- If the backend is served from a different local origin, list exact origins in `SYNAPSE_OLLAMA_ALLOWED_ORIGINS` (comma-separated). Do not expose port `11434` or the companion to the LAN/Internet.

## Checks

```powershell
.\gradlew.bat :app:assembleDevDebug :app:testDevDebugUnitTest :app:compileDevDebugAndroidTestKotlin :app:lintDevDebug :app:assembleProdRelease
```

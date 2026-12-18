# Devi Gemini

DEVI Heartbeat Android assistant with a **single WebView UI** and a
**Gemini-only AI engine**.

## Architecture

- **One UI:** `heartbeat/app/src/main/assets/heartbeat/` (Home, Scan, Voice,
  Mind, Chat and the 3D/neumorphic DEVI design).
- **One navigation:** the 5-item bottom navigation plus a header gear that opens
  the in-app Settings page. There is no second sidebar or native settings stack.
- **One AI engine:** `DeviGeminiClient` (Gemini text, model discovery and TTS).
  OpenRouter/Groq provider screens and the Termux chat dependency are removed.
- **Bridge:** `HeartbeatChat` exposes only chat, live voice, Gemini settings and
  permission methods. API keys never cross into JavaScript.

## Gemini model handling

- Models are discovered live from
  `GET https://generativelanguage.googleapis.com/v1beta/models`.
- `GeminiModelCatalog` separates **text chat**, **TTS/audio**, **image** and
  **embedding** capabilities using `supportedGenerationMethods` plus a
  conservative model-ID guard.
- Audio/image models are rejected before a text request is sent.
- The saved model is preserved only when it is still compatible; otherwise the
  app asks you to choose another model. It never silently substitutes one.
- HTTP 400/401/403/404/429, network timeouts and unsupported modalities get
  distinct messages. One retry is allowed for 429/5xx/IO failures.
- Unit tests: `heartbeat/app/src/test/java/com/devi/assistant/GeminiModelCatalogTest.java`.

## Use

1. Open the gear → **Gemini AI**.
2. Enter the Google AI Studio key and tap **सेव करें**.
3. Tap **Models** to load the text models available to that key, then select one.
4. Tap **टेस्ट करें** to verify the connection. Chat and Live Voice status are
   shown separately.
5. Grant Microphone / Camera / Location from the Permissions section when needed.

## Security and location

- API keys are encrypted with an Android Keystore AES-GCM key
  (`DeviSecretStore`). They are never written to logs, HTML or WebView storage.
- Location is used only when a question needs it, only with foreground
  permission, and coordinates are rounded (~100 m) before being sent to Gemini.

## Build

- CI: **Build Devi Gemini APK** (`.github/workflows/heartbeat-build.yml`) runs
  `:app:testDebugUnitTest` and then `:app:assembleDebug`.
- Locally (JDK 17 + Android SDK 35): from `heartbeat/`,
  `./gradlew :app:testDebugUnitTest :app:assembleDebug`.
- APK output: `heartbeat/app/build/outputs/apk/debug/app-debug.apk`.

## Known pending items

- Real Gemini Live WebSocket audio (current Live Voice = Android STT +
  Gemini text + Android TTS).
- Gemini TTS playback in live chat answers (voice preview exists).
- Chat attachment upload to Gemini (file picker works).
- Gemini-driven phone actions and streaming chat.
- Physical-device verification; the build compiles on CI but UI and voice
  behaviour must be tested on an ARM64 Android device.

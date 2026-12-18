# Devi Gemini

Devi Android app (3.5 base) with a built-in **Gemini model selector** so a wrong/old
model ID cannot cause a silent `HTTP 404` from the API provider.

## What changed (vs. `devi-android-app-main`)

- `heartbeat/app/src/main/java/com/devi/assistant/DeviApiProviderManager.java`
  - Added a built-in Gemini catalogue from **1.5 → 3.8** (`GEMINI_MODELS`), visible in
    **Settings → Model Selection** without any network call.
  - `models.list` failures with 404 no longer wipe the list; the built-in catalogue is
    still shown. Live models from the key are merged into the dropdown after Refresh.
  - A 404 from `generateContent` now automatically retries with another model that
    works for the key, instead of surfacing a raw 404.
  - Safe defaults are applied when the model field is empty.
  - Gemini TTS tries `gemini-3.8-flash-tts`, then the 2.5 TTS models on 404.
- `heartbeat/app/src/main/java/com/devi/assistant/MainActivity.java`
  - Model dropdown is populated at startup and when the provider changes.
  - Save Settings writes a valid default model if the field is empty.
  - Gemini auto-connect prefers the model you selected and reports which model was used.
- New app identity: `com.devi.gemini`, label **Devi Gemini**, version `3.5-gemini` (40).

The original `app/` (Devi 2.7) module is kept as-is for reference.

## Use

1. Open **Settings → API Providers**, enter the Google AI Studio key and save.
2. Open **Settings → Model Selection**, choose **Google Gemini**.
3. Pick a model from the built-in list (e.g. `gemini-2.5-flash`, `gemini-3.8-flash`).
   Tap **Refresh available models** to add models specific to your key.
4. **Settings → API Testing → Test Gemini** to verify.

If a model is not enabled for a key, the app falls back to a working model instead of
showing HTTP 404.

## Build

- With GitHub Actions: run **Build Devi Gemini APK** from `.github/workflows/heartbeat-build.yml`.
- Locally: needs JDK 17 + Android SDK 35. From `heartbeat/`: `./gradlew assembleDebug`.
  Output: `heartbeat/app/build/outputs/apk/debug/app-debug.apk`.

API keys are stored in the app's private preferences / secret store; they are not
bundled into this repository.

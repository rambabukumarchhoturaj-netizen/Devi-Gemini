# AntiGem Engine Integration (Devi Gemini 3.6)

## Source provenance

- Upstream: `Ram-Devi` / AntiGem, branch `devi-ai-build`
- Verified source commit: `05c9277490d681ed6b9df4b195bfbef7e5291ccb`
- License: GPLv3 (upstream project). The bundled bridge binary is built from
  that source tree and remains under GPLv3.
- Built binary: `app/src/main/jniLibs/arm64-v8a/libantigem_bridge.so`
  - build: `GOOS=android GOARCH=arm64 CGO_ENABLED=0 go build -ldflags='-s -w'`
  - size: 16,777,510 bytes
  - SHA-256: `c10901cac186b3dfba8f5ab1e2b33e3b527b836abf4711619698fb9752b733bd`
  - runtime version reported by `/api/health`: `2.0.9-beta.3`
- The older GitHub ZIP snapshot was **not** used as source; it is not HEAD.

## What runs now

- `AntiGemEngine` starts the Go bridge as a private app process bound to
  `127.0.0.1` on a random port with a per-launch 12-character security token
  (`x-ag<token>_9qx` header). Packaged with `useLegacyPackaging true` so Android
  extracts it into the executable `nativeLibraryDir`.
- Engine workspace: `<app filesDir>/antigem/workspace`.
  Engine home: `<app filesDir>/antigem/home` (log: `bridge.log`).
- Real tools exposed in `DeviToolRegistry`:
  - `engine.antigem` — status
  - `files.workspace` — list, read, write, create, delete, rename, patch, search
    (paths restricted to the app workspace, symlink-escape checked). Delete,
    rename, patch and overwriting an existing file each require a live Android
    Allow once / Deny dialog; reads, listing, search and new-file creation stay
    prompt-free.
  - `projects.workspace` — list/create `web`, `python`, `node`, `kotlin`, `cpp`,
    `blank` projects
  - `terminal.shell` — real `/system/bin/sh -c` execution inside the app
    sandbox; each command requires a live Android Allow once / Deny dialog.
    Model-supplied `consent` fields are ignored. Shell has timeout, exit code
    and output cap. The Tools page exposes a safe `echo devi-shell-ok` Test
    button for manual device verification.
- System status JSON includes an `engine` block (ready, status, workspace,
  deviceShell, restarts, healthFailures, lastError, watchdog) and a `consent`
  block; Settings → Connectors renders the live tool registry
  (`toolRegistryJson`).

## Phase 3 — DEVI Brain + AntiGem orchestration

- `DeviCentralMind` is the unified router for WebView chat and native/voice
  `sendQuestion`: `LOCAL_RULE`, `LOCAL_LLM`, `CLOUD`, `BLOCKED` (sensitive,
  missing Cloud consent, missing Paid API consent).
- Cloud requests ask a real Android one-time consent dialog when flags are
  missing. Settings → AI & API and Settings → Privacy show Cloud/Paid consent
  status and toggles; enabling a toggle always opens a real Android Allow/Deny
  dialog. Revoking a toggle blocks cloud requests immediately.
- `DeviGeminiClient.generateConversation` sends the full multi-turn Gemini
  `contents` array; the existing single-turn `generate` is unchanged.
- `DeviToolOrchestrator` runs the tool loop: Gemini → `DEVI_TOOL_CALL` →
  registry/availability check → real tool execution (with real user consent
  where required) → structured result appended back to the Gemini
  conversation → Gemini verifies/recovers/continues → final answer.
  Guardrails: max 6 tool calls, overall 180 s deadline, cancellation token,
  malformed-call feedback, and identical failing call is not re-executed.
  Final answers include a compact "Verified tool results" list so the user
  sees the real outcome/project path even if the model omits it.
- WebView chat and native/voice `sendQuestion` share the same orchestrator;
  a new request cancels the previous one, and `onDestroy` cancels active work
  and dismisses any pending consent dialog.
- `AntiGemEngine` has a health watchdog: every 5 s it checks `/api/health` and
  process liveness. Dead process or two failed health checks stop the engine
  and schedule restart with exponential backoff (1 s → 30 s). Diagnostics
  (`AntiGemEngine` tag) contain no token, API key or user content. Tools
  report Unavailable while the engine is recovering.

## Side-by-side test APK (Option B)

- Normal build: `applicationId com.devi.gemini` (existing app untouched).
- Test build: pass `-PsideBySideTest` to Gradle. It produces
  `applicationId com.devi.gemini.antigemtest`, version
  `3.6-gemini-antigemtest`, label `DEVI AntiGem Test`, signed with the local
  debug keystore (same debug cert as the normal build, but a separate package
  and UID). It can be installed next to the old `com.devi.gemini` app; the test
  app has its own app data and its own Gemini API key setting.
- Built test APK (outside the repo, for user-side manual install):
  `/data/user/0/ai.antidev/files/usr/tmp/opencode/DEVI-AntiGemTest-3.6-gemini-antigemtest.apk`
  - size: 22,381,210 bytes
  - SHA-256: `29a77e0a62d01d88db2f5503a53d93b3ddd38087b8f18dfb957367f2e01a3f61`
  - verified: package `com.devi.gemini.antigemtest`, versionCode 41,
    versionName `3.6-gemini-antigemtest`, label `DEVI AntiGem Test`,
    `extractNativeLibs=true`, bridge `lib/arm64-v8a/libantigem_bridge.so`
    present with the SHA-256 above, APK Signature Scheme v2 verified.
- Normal debug APK (outside the repo):
  `/data/user/0/ai.antidev/files/usr/tmp/opencode/DEVI-Gemini-3.6-gemini-normal-debug.apk`
  - size: 22,381,190 bytes
  - SHA-256: `a5c8bed257247560c901bcdae41fcb52f4cbc40fd6c5324ec8009022bf6a610d`
  - verified: package `com.devi.gemini`, versionName `3.6-gemini`, label
    `Devi Gemini`, bridge SHA-256 unchanged.
- Do not uninstall or replace the old `com.devi.gemini` app for testing.
- Install flow (needs user action on device): serve the APK from a temporary
  loopback HTTP server (`127.0.0.1:<port>`), open it in the phone browser and
  confirm the system package installer; then enter a Gemini API key inside the
  test app and run the manual checks below.

## Test evidence (this Phase 3 work)

- JVM unit tests: 55/55 pass (7 classes: CentralMind 5, GeminiClient 8,
  ToolOrchestrator 9, ToolRegistry 11, ModelCatalog 9, SpeechChunker 7,
  VoiceCatalog 6).
- Web tests: settings structure 314/314 pass; navigation 26/26 pass.
- `:app:assembleDebug` and `-PsideBySideTest :app:assembleDebug` both succeed
  and produce the verified APKs listed above.
- Except for the user-side manual install and in-app checks below, device
  verification is still pending (this environment cannot install or launch
  another UID's app).

## Device verification status

- Verified in this environment (Termux/TMP, separate process): bridge health,
  token rejection/acceptance, file operations, all six project templates and
  `/system/bin/sh` execution.
- Verified by JVM unit tests: registry availability, tool-call protocol
  parsing/stripping, CentralMind routing/consent decisions, multi-turn Gemini
  request/response shaping, orchestration loop (multi-step project flow,
  failure feedback/recovery, repeated failing call guard, step limit,
  cancellation), and shell/file consent metadata.
- **Not yet verified on an installed app process:** Android extraction into
  `nativeLibraryDir`, inside-app `/api/health`, real Gemini WebView/voice tool
  call, real Allow/Deny dialog taps, watchdog crash recovery on device, and
  preservation of the existing installed app's data. This environment has no
  `adb`/root and cannot launch or install `com.devi.gemini` from Termux
  (`SecurityException`); installation is done by the user on the phone.
- Manual checks after installing the side-by-side test APK:
  1. Settings → AI & API: save a separate Gemini API key, test connection,
     enable Cloud/Paid consent and confirm the real dialog appears.
  2. Settings → Connectors: `engine.antigem` status and Test; `terminal.shell`
     Test (`echo devi-shell-ok`) must show Allow/Deny and only run on Allow.
  3. Chat: "DEVI, मेरे लिए एक वेबसाइट बनाओ" → observe tool progress, real
     project path, files in workspace; repeat with delete/overwrite to verify
     file consent dialogs.
  4. Check `logcat` tags `AntiGemEngine` and `DeviOrchestrator` for real
     startup/health/tool lines (no secrets logged).

## Still unavailable (honestly reported as Unavailable)

- `connector.github`: the bridge's git routes need a `git` binary, which the
  app sandbox does not ship; GitHub REST client is not wired yet.
- `tool.apk_builder`: needs an on-device JDK/Android SDK toolchain (AntiGem's
  full ~400 MB Termux rootfs setup has not been ported/installed).
- `connector.pc`, `tool.browser`, `tool.website_builder`, `file.attachments`:
  placeholders remain unavailable until real backends exist.

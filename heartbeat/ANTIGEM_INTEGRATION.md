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
    (paths restricted to the app workspace, symlink-escape checked)
  - `projects.workspace` — list/create `web`, `python`, `node`, `kotlin`, `cpp`,
    `blank` projects
  - `terminal.shell` — real `/system/bin/sh -c` execution inside the app
    sandbox (consent required, timeout, exit code + output)
- System status JSON includes an `engine` block; Settings → Connectors renders
  the live tool registry (`toolRegistryJson`).

## Still unavailable (honestly reported as Unavailable)

- `connector.github`: the bridge's git routes need a `git` binary, which the
  app sandbox does not ship; GitHub REST client is not wired yet.
- `tool.apk_builder`: needs an on-device JDK/Android SDK toolchain (AntiGem's
  full ~400 MB Termux rootfs setup has not been ported/installed).
- `connector.pc`, `tool.browser`, `tool.website_builder`, `file.attachments`:
  placeholders remain unavailable until real backends exist.

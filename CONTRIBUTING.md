# Contributing

Thanks for your interest. This is a deliberately small app: a Quick Settings tile that
toggles Bluetooth in one tap. The tile is the product; the setup screen exists to grant
the Nearby-devices permission and add the tile.

## Before you start

Please read [`docs/journey.md`](docs/journey.md) (why the project exists, what the
`targetSdk = 32` compatibility layer costs, and what is still unproven) and
[`AGENTS.md`](AGENTS.md) (decisions that must not be "fixed" away). Two rules in
particular:

- **`targetSdk` stays at 32.** Raising it to 33+ removes the one-tap toggle this app
  exists to provide. `compileSdk` is a separate setting and may move independently.
- **No external toggle intent/API.** Do not add a public broadcast, service, or activity
  intent that lets other apps toggle Bluetooth (see `AGENTS.md` for the reasoning).

Also note: **`docs/journey.md` is append-only.** It is a diary — add dated entries at
the end when understanding changes; do not rewrite or delete earlier entries.

## Prerequisites

| Tool | Version |
| --- | --- |
| JDK | 17 or newer (CI uses Temurin 21) |
| Android SDK Platform | API 35 (`platforms;android-35`) |
| Android SDK Build-Tools | 35.0.0 |

## Build and test

```powershell
.\gradlew.bat assembleDebug                          # debug APK
.\gradlew.bat lintDebug testDebugUnitTest assembleDebug
```

Unit tests cover the pure tile-state mapping (`BluetoothHelperMappingTest`) and the
profile-proxy state machine (`ProfileProxySessionTest`). Screenshot tests render the
setup screen in every state (light and dark) with Paparazzi. After any UI change,
re-record the golden images and commit them:

```powershell
.\gradlew.bat recordPaparazziDebug
```

The goldens live in `app/src/test/snapshots/images/` and are verified in CI — they are
committed on purpose. The generated Paparazzi HTML report under `app/build/reports/`
is gitignored build output.

Debug builds install as `com.bluetoothquicktile.app.debug` (`applicationIdSuffix = ".debug"`),
so they coexist with the release app on a test device instead of conflicting with it. Both
installs show a tile labelled **Bluetooth** — remove the one you are not testing from Quick
Settings.

## Pull requests

- Target `main`; CI (lint + tests + Paparazzi verify + debug build) must pass.
- Keep changes behaviour-preserving unless the PR says otherwise, and call out any
  intentional behaviour change explicitly.
- User-facing text belongs in `res/values/strings.xml` (see `docs/development.md`).
- If you test on a real device, please record the device/Android/OEM/result in the
  tested-on table in `bugs.md` — that table is how the project's central compatibility
  claim stays honest.

## Releasing

Releases are maintainer-run: bump `VERSION`, merge to `release`, and the release
workflow tags and publishes. See `docs/development.md` for signing details. Please do
not bump `VERSION` in a normal PR.

# Development

How to build, verify, and ship this app.

---

## Prerequisites

| Tool | Version | Notes |
| --- | --- | --- |
| JDK | 17 or newer | CI uses Temurin 21 |
| Android SDK Platform | API 35 (`platforms;android-35`) | Needed for `compileSdk` |
| Android SDK Build-Tools | 35.0.0 | |
| Gradle | supplied by wrapper | 8.10.2, no separate install |

`compileSdk` is 35. `minSdk` is 24. The Android Gradle Plugin is 8.7.2, which requires Gradle 8.9+.

---

## Build

```powershell
.\gradlew.bat assembleDebug
```

Debug output lands at:

```text
app/build/outputs/apk/debug/BluetoothQuickTile-debug.apk
```

```powershell
.\gradlew.bat assembleRelease
```

Release output lands at:

```text
app/build/outputs/apk/release/BluetoothQuickTile-release.apk
```

The local filename is pinned in `app/build.gradle.kts` through the deprecated `applicationVariants`
block rather than left to the default `<module>-<buildType>.apk` convention. The release workflow
then copies it to the versioned asset name `BluetoothQuickTile-v<VERSION>-release.apk` (plus its
`.sha256`) for upload, and the README links to the `releases/latest` page — a direct
`latest/download/<asset>` URL would need the exact versioned name and would go stale every release.

### Signing

`app/build.gradle.kts` looks for `app/release.keystore`. Passwords come from the environment:

| Variable | Default when unset |
| --- | --- |
| `KEYSTORE_PASSWORD` | `android` |
| `KEY_ALIAS` | `release` |
| `KEY_PASSWORD` | `android` |

Those defaults are for **local** builds only. CI requires all four secrets to be set and fails
before building if any is missing, because the signature has to stay identical across releases.

If `app/release.keystore` is absent, the release build falls back to the **debug key** so a local
build still produces something installable. That is a development convenience only. CI refuses to
run without `KEYSTORE_BASE64`, so a debug-signed artifact can never reach a public release.

Debug builds use `applicationIdSuffix = ".debug"` (`com.bluetoothquicktile.app.debug`), so a
local debug install coexists with the release app instead of failing with a signing/package
conflict. Note both installs show a **Bluetooth** tile with the same label — remove the one you
are not testing from Quick Settings to avoid toggling via the wrong install.

Keep the keystore out of git. `.gitignore` already excludes `*.keystore` and `*.jks`.

---

## Releasing

The version lives in one file, `VERSION` at the repo root. Gradle reads it for `versionName`, and
the workflow tags the release `v<VERSION>`.

1. Bump `VERSION`, for example `1.0.1` to `1.0.2`.
2. Merge that change into the `release` branch.

That is the entire release action.

The workflow triggers only when `VERSION` changes, so unrelated pushes to `release` do nothing. It
also fails if the tag already exists, and the publish step leaves `allowUpdates` off, so a release
cannot be silently overwritten. Use **Run workflow** on the Actions tab for a manual run, which
ignores the path filter.

### Required secrets

| Secret | Purpose |
| --- | --- |
| `KEYSTORE_BASE64` | Base64 of `release.keystore`. The job fails if unset. |
| `KEYSTORE_PASSWORD` | The job fails if unset. |
| `KEY_ALIAS` | The job fails if unset. |
| `KEY_PASSWORD` | The job fails if unset. |

None of these have a CI default. `KEYSTORE_BASE64` is the signature: a key generated per run would
be unrecoverable, so every release would be signed differently and no user could upgrade over the
previous one. Failing the job is the only safe response.

### Pipeline

Seven steps: checkout, JDK 21, validate version/tag/keystore, build, checksum the APK,
package source, publish.

The third step does all the validation up front so nothing expensive runs first: it rejects an
empty `VERSION`, a tag that already exists, a missing keystore secret, and a missing password or
alias.

Only the release APK is uploaded — renamed to `BluetoothQuickTile-v<VERSION>-release.apk` —
together with its SHA-256 checksum file (`BluetoothQuickTile-v<VERSION>-release.apk.sha256`) so
sideloading users can verify the download. The source is attached as `source.zip` via `git archive`.
Publishing goes through a **draft** release with all assets attached, then publishes it: this
repository uses immutable releases, which reject asset uploads to an already-published release
(the failure mode that killed the first v1.0.3 attempt).

### versionCode

`versionCode` is `2` and is **not** derived from `VERSION`. The app is sideloaded rather than
Play-distributed, so Android accepts updates at the same code. Bump it manually alongside `VERSION`
if you ever move to a store that enforces increases.

---

## Why targetSdk is 32

`app/build.gradle.kts` pins `targetSdk = 32` and lint's `ExpiredTargetSdkVersion` check is disabled.

This is deliberate, and it is the reason the app works as intended. Android 13 (API 33) began
restricting `BluetoothAdapter.enable()` and `disable()` for apps targeting API 33 and above, and
Android 14 and 15 enforce it. Apps targeting API 32 and below run in a backward-compatibility mode
where those calls still take effect without a system dialog.

Raising `targetSdk` would remove the one-tap behaviour the app exists to provide. See
`docs/journey.md` for the full reasoning and the Play Store consequence.

---

## Layout

```
app/src/main/java/com/bluetoothquicktile/app/
  BluetoothHelper.kt                       state resolution, toggle, profile proxies
  ProfileProxySession.kt                   delivered-once A2DP/Headset query state machine
  BluetoothTileService.kt                  QS tile lifecycle and tap handling
  BluetoothStateReceiver.kt                manifest receiver + shared broadcast filter
  BluetoothSettingsTrampolineActivity.kt   long-press -> system Bluetooth settings
  MainActivity.kt                          permission flow and settings entry
  ui/                                      Compose setup screen (MainScreen, PermissionCard,
                                           AppSplitButton, AppIcons, theme/)
app/src/test/java/com/bluetoothquicktile/app/
  BluetoothHelperMappingTest.kt            pure tile-state mapping unit tests
  ProfileProxySessionTest.kt               profile-proxy race/timeout unit tests
  ui/MainScreenScreenshotTest.kt           Paparazzi screenshots, light + dark
app/src/test/snapshots/images/             Paparazzi golden images (committed on purpose)
```

There is no `res/layout/` directory. The UI is pure Compose; the old `activity_main.xml` was dead
weight and has been deleted.

The tile is the product. Everything under `ui/` is first-run setup and diagnostics, most of which a
user opens once.

---

## Conventions

### State must not travel through display strings

`BluetoothHelper.resolveTileInfo` returns a `BluetoothCondition` enum alongside the display
strings. Callers switch on the enum. Do not reintroduce string comparison to derive state: a device
named `On` or `Connecting...` is legal BLE naming and would be misread, and translating the
substrings would silently desync the UI.

### Permission handling

`BLUETOOTH_CONNECT` is required on API 31+. `BluetoothAdapter.getState()`, `isEnabled`,
`getName()` and `getAddress()` all throw `SecurityException` without it, and the fallbacks are
guarded too, since they need the same permission.

Read state through `BluetoothHelper.readAdapterState` and `readIsEnabled`. Both return `null` when
the state cannot be read. **`null` means unknown, not off.** Never map it to a disabled state, and
never guess a direction to toggle in.

`BluetoothCondition.UNAVAILABLE` carries the *unknown* meaning. Note that the `Tile` state and the
condition are separate decisions: the condition must be `UNAVAILABLE` so no UI asserts a false
fact, but `resolveTileInfo` keeps the tile on `Tile.STATE_INACTIVE` because SystemUI does not
dispatch clicks to an unavailable tile. Reporting `Tile.STATE_UNAVAILABLE` here is what made the
tile permanently inert before v1.0.2.

### Localization

All user-facing text lives in `res/values/strings.xml` and is read through `stringResource`. A
translation is a new `values-<locale>/strings.xml` and nothing else. SDK numbers shown in-app come
from `BuildConfig`, so that text cannot drift out of sync with the build settings.

### Tile refresh

The tile has **no** receiver of its own. `BluetoothStateReceiver` is declared once in the manifest
and calls `requestListeningState` for every adapter and profile change, which brings SystemUI to
`onStartListening`, which refreshes. Registering a second receiver inside the service would receive
those same broadcasts and refresh again.

`refreshTile()` is private and debounced by `REFRESH_COALESCE_MS`, so a burst of broadcasts costs
one A2DP/Headset profile-proxy round trip rather than one per action. `onTileAdded`,
`onStartListening` and the post-toggle reconcile all go through it; queued work is dropped in
`onStopListening`, `onTileRemoved` and `onDestroy`.

---

## Verification status

> Historical note (superseded 2026-12-05): an earlier version of this section described a local
> machine where builds failed before reaching any app source because no usable `android-35` SDK
> platform was installed for `compileSdk = 35`. That was an environment gap, not a repo defect,
> and it is resolved — see the dated entry appended to `docs/journey.md`.

Local verification now runs on the maintainer machine and in CI (`.github/workflows/ci.yml`, on
every pull request and push to `main`):

```powershell
.\gradlew.bat lintDebug testDebugUnitTest verifyPaparazziDebug assembleDebug
```

What that covers:

- **Lint** (`lintDebug`), including resource/manifest checks.
- **Unit tests** for the pure tile-state mapping and the profile-proxy state machine
  (delivered-exactly-once, timeout, and the A2DP→HEADSET fallback race).
- **Paparazzi screenshot tests** rendering the setup screen in every state, light and dark.
  Golden images are committed under `app/src/test/snapshots/images/`; re-record after UI
  changes with `.\gradlew.bat recordPaparazziDebug`. Generated Paparazzi reports under
  `app/build/reports/paparazzi/` are gitignored build output.

What automated tests still cannot prove is anything that needs real Bluetooth hardware or
SystemUI: the `targetSdk 32` compat layer across devices/Android versions, headset-only device
names, the permission-denied path, tile long-press behaviour, and refresh coalescing. Those are
tracked — with the tested-on device records — in [`bugs.md`](../bugs.md), which is the single
source for that list. (There are still no instrumented `androidTest` tests.)

---

## Known gaps

- **Play Store is not an option.** Google Play requires new apps and updates to target API 36 as of
  August 31 2026. This app targets 32, so uploads are rejected. Distribution is GitHub Releases and
  sideloading. See `docs/journey.md`.
- **The shade does not collapse after a successful tap.** `startActivityAndCollapse(Intent)` throws
  `UnsupportedOperationException` on API 34 and above, and there is no collapse-only overload, so
  the panel stays open. Left as-is deliberately.
- **Release signing is fail-closed on CI secrets.** If `KEYSTORE_BASE64` (or any companion
  secret) is unset in the repository settings, the release job fails before building rather than
  publishing a throwaway-signed APK nobody could upgrade over. That is intended, but it means
  the signing path is only proven once a release has been cut with the secrets present — confirm
  they are configured in repo settings before relying on the next release.
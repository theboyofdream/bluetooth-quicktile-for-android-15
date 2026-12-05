# Bluetooth Quicktile

[![CI](https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/actions/workflows/ci.yml/badge.svg)](https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/theboyofdream/bluetooth-quicktile-for-android-15)](https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-API%2024%2B-brightgreen)](https://developer.android.com/about/versions)

A native **Kotlin** app that adds a **Bluetooth Quick Settings tile** which toggles Bluetooth in
one tap, without the multi-step bottom sheet Android 13+ uses.

<p>
  <img src="docs/screenshots/light/bluetooth-connected.png" width="250" alt="Setup screen showing Bluetooth on and connected to a device">
  <img src="docs/screenshots/light/bluetooth-off.png" width="250" alt="Setup screen showing Bluetooth off">
</p>

Every setup-screen state in light and dark: see the [screenshot gallery](docs/screenshots/README.md).

> **Not on Google Play, by design.** One-tap toggle needs `targetSdk = 32`; Play requires API 36 as
> of August 2026. See [docs/journey.md](docs/journey.md).

> **Works in practice, verified on one device only.** v1.0.2 has been installed and toggled
> Bluetooth successfully. It relies on Android 14/15 still honouring the API 32 compatibility path
> for `BluetoothAdapter.enable()`, so it may break in a future OS release. Not yet confirmed
> across devices or versions — see [tested-on records](bugs.md#tested-on-records).

## Requirements

- Android 7.0 (API 24) or newer.
- A device with a Bluetooth radio (devices without one are supported; the tile reports
  `Unavailable` there).
- Sideloading is required — this app is distributed via GitHub Releases, not Google Play.

## Install

Download the latest release from [**GitHub Releases**](https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/releases/latest):
the versioned APK asset `BluetoothQuickTile-v<VERSION>-release.apk` (for example
`BluetoothQuickTile-v1.0.2-release.apk`) and its matching `.sha256` checksum, then:

```powershell
adb install -r .\BluetoothQuickTile-v<VERSION>-release.apk   # use the exact filename you downloaded
```

Verify the download first (optional but recommended): compare
`Get-FileHash .\BluetoothQuickTile-v<VERSION>-release.apk -Algorithm SHA256` on Windows, or
`sha256sum -c BluetoothQuickTile-v<VERSION>-release.apk.sha256` on Linux/macOS, against the checksum
file attached to the release. Releases are signed with the same keystore every time, so
`adb install -r` upgrades over a previous install without losing your tile placement.

Then add the tile: pull the shade down twice, tap the edit (pencil) icon, and drag **Bluetooth**
into your active tiles. You can also open the app from the launcher and tap
**Add tile to Quick Settings**.

Tap it. Grant the **Nearby devices** prompt if asked. Now a single tap toggles Bluetooth; long-press
opens the system Bluetooth settings.

## The tile

| Subtitle | Meaning |
| :--- | :--- |
| `Off` | Adapter off, or turning off |
| `On` | Adapter on, nothing connected |
| `Connecting…` | Adapter turning on |
| `<Device Name>` / `90% battery` | A device is connected: the tile label becomes the device name (e.g. *"Pixel Buds Pro"*, like the stock tile) and the subtitle shows its battery level when the device reports one, otherwise `Connected` |
| `Tap to set up` | Shown until **Nearby devices** is granted; tap to open the app |
| `Unavailable` | No Bluetooth radio on this device, or its state could not be read |

## Design notes

The tile is the whole product. The app itself is a setup and diagnostics screen — reachable from
the launcher, from system app settings, or by tapping the tile before the permission is granted —
and most people open it once. Tapping the tile when the permission is missing opens the app to
request it.

The interesting part is the mechanism: Android 13 restricted `BluetoothAdapter.enable()` and
`disable()` for apps targeting API 33+, and holding `targetSdk = 32` keeps the old behaviour alive.
That single line is what the project is built around, and what keeps it off the Play Store.

## Compatibility and testing

The one-tap toggle depends on Android still honouring the API 32 compatibility path, which can
change without notice in a future release. v1.0.2 is confirmed working on a Moto G64 5G running
Android 15; device, Android version, and OEM coverage is tracked in the
[tested-on records](bugs.md#tested-on-records) in `bugs.md`. Reports with device model, Android
version, and OEM skin (the setup screen shows the app version at the bottom) are especially
useful — see the bug-report template.

Known limitation: connected-device names are resolved via the A2DP and Headset (HFP) profiles.
Devices connected only via other profiles (e.g. BLE-only peripherals, LE Audio, HID) may show
plain `On` instead of a name. Battery percentage is best-effort: there is no public API to query
it (the stock tile uses privileged SystemUI APIs), so the tile shows the last level reported via
the Bluetooth stack's battery broadcast while the app is running, and plain `Connected` when no
level has been reported.

## Troubleshooting

- **The tile isn't in the tile list.** Pull the shade down twice and tap the pencil/edit icon to
  customise tiles (wording varies by OEM), then drag **Bluetooth** into the active panel. The
  app's setup screen has an **Add tile to Quick Settings** button on Android 13+.
- **The tile says `Tap to set up`, or toggling does nothing.** Grant **Nearby devices** (the
  permission card on the setup screen walks through it, including the settings path if Android
  stopped asking). Without it the app cannot read or change Bluetooth state.
- **A system prompt appears when turning Bluetooth on.** That means the direct `enable()` call
  was refused on this device/Android version and the app fell back to the system dialog. There
  is no equivalent prompt for turning off, so a refused off simply leaves Bluetooth on.
- **The tile shows `On` but a device is connected.** The device may be connected over a profile
  this app does not query for names (see the limitation above), or its name is unreadable.
  Opening system Bluetooth settings from the long-press always shows the full device list.
- **I removed the tile and can't find the app.** Open **Bluetooth Quicktile** from your launcher
  (it has a launcher icon) or from Settings → Apps, then re-add the tile.
- **Why sideload, not Play Store?** Play requires `targetSdk` 36+; this app deliberately targets
  32 so the one-tap toggle works. The trade-off is documented in
  [docs/journey.md](docs/journey.md).

## Documentation

| Document | Covers |
| --- | --- |
| [docs/journey.md](docs/journey.md) | Why the app exists, how the compatibility layer works, what it costs, and what is still unproven |
| [docs/development.md](docs/development.md) | Building, signing, releasing, code conventions, and current verification status |
| [bugs.md](bugs.md) | Open findings, deliberate decisions that look like bugs, tested-on device records |
| [CHANGELOG.md](CHANGELOG.md) | Release history |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Build/test workflow and project constraints for contributors |

## Build from source

Requires JDK 17 and Android SDK 35.

```powershell
.\gradlew.bat assembleRelease   # app/build/outputs/apk/release/BluetoothQuickTile-release.apk
.\gradlew.bat assembleDebug     # app/build/outputs/apk/debug/BluetoothQuickTile-debug.apk
.\gradlew.bat lintDebug testDebugUnitTest assembleDebug   # lint + unit/screenshot tests + debug APK
```

Without a local `app/release.keystore`, the release build falls back to the debug key. CI requires
all four signing secrets and fails before building if any is missing, so a debug-signed or
differently-signed artifact can never reach a public release.

To release: bump `VERSION`, then merge into `release`. That triggers the workflow, which tags
`v<VERSION>` and attaches it as `BluetoothQuickTile-v<VERSION>-release.apk` with its SHA-256
checksum. The job refuses to run if that tag
already exists.

## Licence

MIT. See [LICENSE](LICENSE).

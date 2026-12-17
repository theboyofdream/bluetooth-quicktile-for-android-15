# Bluetooth Quicktile

**One tap in Quick Settings = Bluetooth on or off.** No multi-step sheet, no popups. Android 15's stock tile makes you dig through a panel; this one just toggles.

---

<p align="center">
  <a href="https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/releases/latest">
    <img src="docs/badges/badge_download_android_apk.svg" alt="Download APK" height="60">
  </a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%20%22com.bluetoothquicktile.app%22%2C%20%22url%22%3A%20%22https%3A%2F%2Fgithub.com%2Ftheboyofdream%2Fbluetooth-quicktile-for-android-15%22%2C%20%22author%22%3A%20%22theboyofdream%22%2C%20%22name%22%3A%20%22Bluetooth%20Quicktile%22%7D">
    <img src="docs/badges/badge_obtainium.png" alt="Get it on Obtainium" height="60">
  </a>
</p>

<p align="center">
  <a href="https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/actions/workflows/ci.yml">
    <img src="https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/actions/workflows/ci.yml/badge.svg" alt="CI">
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="License: MIT">
  </a>
  <a href="https://developer.android.com/about/versions">
    <img src="https://img.shields.io/badge/min%20Android-7%20(API%2024)-brightgreen" alt="Minimum Android 7">
  </a>
</p>

---

<p align="center">
  <img src="docs/screenshots/light/bluetooth-off.png" width="200" alt="Bluetooth off">
  <img src="docs/screenshots/light/bluetooth-on.png" width="200" alt="Bluetooth on, nothing connected">
  <img src="docs/screenshots/light/bluetooth-connecting.png" width="200" alt="Bluetooth turning on">
  <img src="docs/screenshots/light/bluetooth-connected.png" width="200" alt="Connected device with battery level">
</p>

<p align="center"><sub>Off · On · Turning on · Connected (with battery)</sub></p>

All states in light and dark: [screenshot gallery](docs/screenshots/README.md).

## How it works

The app targets `targetSdk = 32`, so Android 15 keeps running it on the API 32 compatibility
path, where a direct `BluetoothAdapter.enable()` still works. That's what makes true one-tap
possible. Full story in [docs/journey.md](docs/journey.md).

## Install

**Installs on:** Android 7+ (minSdk 24). **Tested on:** Moto G64 5G, Android 15.

1. **Download** `BluetoothQuickTile-v<VERSION>-release.apk` from
   [GitHub Releases](https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/releases/latest)
2. **Install it:** just open the APK on your phone, or use adb:
   ```bash
   adb install -r BluetoothQuickTile-v<VERSION>-release.apk
   ```
3. **Add the tile:** shade down twice → pencil → drag **Bluetooth** in
   (or tap **Add tile to Quick Settings** in the app)
4. **Tap the tile** and grant **Nearby devices** if asked — one tap toggles Bluetooth,
   long-press opens Bluetooth settings

The tile shows `Off`/`On`, or your connected device's name + battery / profile
(`Audio`, `Headset`, `Input`); `Tap to set up` means it needs the Nearby devices permission.

> **Heads up:** not on Google Play by design (Play requires API 36 as of August 2026, and one-tap
> needs `targetSdk = 32` — see [journey.md](docs/journey.md)). It leans on Android still honouring
> the compat path, so a future OS update could break it.
>
> **Got a different phone?** Open an issue with your device + Android version so it can be added
> to the [tested-on records](bugs.md#tested-on-records).

> **Automatic updates:** tap the **Get it on Obtainium** badge at the top.
> **Verify download (optional):** `Get-FileHash .\BluetoothQuickTile-v<VERSION>-release.apk -Algorithm SHA256`
> (Windows) or `sha256sum -c BluetoothQuickTile-v<VERSION>-release.apk.sha256` (Linux/macOS).
> Same signing key every release, so upgrades keep your tile placement.

<details>
<summary><b>Troubleshooting</b></summary>

**What the tile subtitles mean:**

| Subtitle | Meaning |
| :--- | :--- |
| `Off` | Adapter off, or turning off |
| `On` | Adapter on, nothing connected |
| `Connecting…` | Adapter turning on |
| `<Device Name>` / `90% battery` / `Audio` | Connected: label becomes the device name (like the stock tile); subtitle is its battery level when reported, else the device-class profile (`Audio`, `Headset`, `Input`), else `Connected` |
| `2 devices` | Multiple devices connected: label stays `Bluetooth`, matching the stock tile |
| `Tap to set up` | Shown until **Nearby devices** is granted; tap to open the app |
| `Unavailable` | No Bluetooth radio, or its state could not be read |

Battery % is best-effort (no public API to query it — the stock tile uses privileged SystemUI
APIs), and device names come from the A2DP/HFP profiles; other profiles may show plain `On`.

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
  this app does not query for names (e.g. BLE-only peripherals, LE Audio, HID), or its name is
  unreadable. Opening system Bluetooth settings from the long-press always shows the full list.
- **I removed the tile and can't find the app.** Open **Bluetooth Quicktile** from your launcher
  (it has a launcher icon) or from Settings → Apps, then re-add the tile.

</details>

## Build from source

See [docs/development.md](docs/development.md) — prerequisites, build/test commands, signing,
and the release process.

## Docs

- [🚀 Project Journey](docs/journey.md): history, milestones, and why it targets API 32
- [🛠️ Development Guide](docs/development.md): setup, build, and release workflow
- [🐛 Bugs & tested devices](bugs.md): known issues, plus tested-on records — add yours there
- [📃 Changelog](CHANGELOG.md): release history
- [🤝 Contributing](CONTRIBUTING.md): PRs welcome, device reports especially

## Feedback

Found a bug or got it working on another phone? [Open an issue](https://github.com/theboyofdream/bluetooth-quicktile-for-android-15/issues).

If this saved you some taps, a ⭐ helps others find it.

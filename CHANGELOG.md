# Changelog

All notable changes to this project are documented here, following
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions are tagged releases;
the app version itself comes from the `VERSION` file.

## [Unreleased]

## [1.0.6] - 2026-12-18

### Fixed

- Connected tile subtitle now mirrors the stock Android 15 Bluetooth tile when no battery
  level is reported: instead of always saying `Connected`, it shows the device-class
  profile (`Audio` for A2DP, `Headset` for HFP, `Input` for HID, in AOSP's precedence
  order), falling back to `Connected` only when the class is unreadable or unmatched.
  A connected laptop now shows `Audio` like the system tile.
- Multiple simultaneously connected devices (e.g. laptop + earbuds) now mirror the stock
  tile: label stays `Bluetooth` and the subtitle shows `<n> devices` instead of only the
  first device found. Device discovery now combines the A2DP and HEADSET profile proxies
  (deduplicated by address) rather than stopping at the first result.

## [1.0.5] - 2026-12-17

### Fixed

- Connected device battery % could stay frozen at its connection-time value for hours
  (e.g. 87% while the device was actually at 13%): the battery-level receiver was
  dynamically registered only while the shade was open, so every update in between was
  missed. A manifest receiver now listens for the stack's battery-level broadcast (sent
  with `FLAG_RECEIVER_INCLUDE_BACKGROUND`) and persists the last level, so it stays
  current even while no UI component is alive; cached levels are cleared when Bluetooth
  turns off.

## [1.0.4] - 2026-12-05

### Changed

- Licence changed from GPL-3.0 to MIT. Copies distributed under earlier tags remain
  under their original licence terms.
- Debug builds now use the `com.bluetoothquicktile.app.debug` package id
  (`applicationIdSuffix = ".debug"`), so a local debug install coexists with the
  release app instead of failing with a signing/package conflict.
- Documentation corrected and consolidated: launcher-icon and verification-status
  statements in the README/`docs/development.md` reconciled with the shipped app and
  the tested-on table in `bugs.md`; `docs/journey.md` (append-only diary) gains a dated
  correction entry instead of rewritten history.
- An unrecognised/unreadable Bluetooth adapter state now reports "Unavailable" on the
  tile instead of falsely claiming "Off" (tile remains tappable, as before).

### Added

- CI workflow on pull requests and pushes to `main`: lint, unit tests, Paparazzi
  screenshot verification, and a debug build.
- Unit tests for the tile-state mapping and the A2DP/Headset profile-proxy state
  machine; Paparazzi screenshot tests for every setup-screen state (light and dark),
  with golden images committed under `app/src/test/snapshots/images/`.
- Release workflow now publishes the APK under a versioned asset name
  (`BluetoothQuickTile-v<VERSION>-release.apk`) with a SHA-256 checksum file alongside it.
- App version shown on the setup screen; Dependabot for Gradle and GitHub Actions;
  bug/feature issue templates collecting device, Android, and OEM details.

### Fixed

- Tile/setup screen could show "Connecting…" (or a stale device name) after Bluetooth
  was toggled off: an in-flight profile query landing after toggle-off applied its
  captured result unconditionally. Profile results are now validated against the
  adapter's current state when they land, and superseded refreshes are discarded.
- Rapid on→off tile taps (within the adapter's TURNING_ON transition) lost the off
  intent because `disable()` mid-transition can be ignored by the stack. The tile now
  remembers the tap's desired end-state and enforces it via reconcile retries once the
  adapter settles, and pending refreshes survive the shade collapsing on tap instead
  of freezing the tile at its last subtitle.
- Tile/setup screen flickered through transient states during enable/disable and
  device auto-(repeat)connect (On → Off → Connecting… → device name, and in reverse).
  "Connecting…" now means only the adapter turning on — a profile that is still
  connecting reports plain "On" until it is actually connected — and lagging adapter
  reads contradicting the latest tap's intent are suppressed until the adapter settles.
- Connected tile now mirrors the stock tile: the device name becomes the tile label and
  the subtitle shows the device's battery percentage when reported (best-effort via the
  Bluetooth stack's battery-level broadcast; there is no public query API), otherwise
  "Connected".

### Internal

- Behaviour-preserving refactors: extracted `ProfileProxySession` and the pure
  tile-state mapping in `BluetoothHelper`, a shared tile-launch helper in
  `BluetoothTileService`, a shared Bluetooth-settings opener, and a shared
  split-button component for the hero and permission cards.
- Hero pulse animation now respects the system animator-duration (reduced motion)
  setting. Backup rules exclude the permission-requested flag from cloud backup and
  device transfer.

## [1.0.2] - 2026-10-06

### Added

- One-tap Bluetooth Quick Settings tile (direct `enable()`/`disable()` via the
  `targetSdk = 32` compatibility layer), with subtitles for Off, On, Connecting, and
  the connected device's name.
- Setup/diagnostics screen: Nearby-devices permission flow (granted/denied/blocked),
  live tile preview, one-tap "add tile" request, and links to Bluetooth and app
  settings.
- Long-pressing the tile opens system Bluetooth settings.
- GitHub Releases distribution with a pinned APK filename and fail-closed release
  signing in CI.

### Fixed

- First-launch crash when `BLUETOOTH_CONNECT` was missing (adapter reads now fail
  soft to "unknown" instead of throwing).
- Headset-only devices showing "On" instead of their name (A2DP disconnect race in
  profile-proxy resolution).
- Tile becoming permanently inert after an unreadable adapter state.

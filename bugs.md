# Open Findings — `bluetooth-quicktile-for-android-15`

This file lists only what is **still broken**. Everything resolved has been removed; the history is
in the commit log (`5d3857e`, `b30a705`, `8606103`, `8bc0572`) and in the review that produced those
commits, not here.

Severity: **S1** = crash / security / ships broken, **S2** = wrong behaviour, **S3** = cosmetic.

---

## 1. S2 — Automated tests exist; hardware paths still uncovered

**Resolved locally (2026-12-05):** the earlier "build cannot be verified locally" finding is
closed. It was an environment gap on the maintainer machine (no usable `android-35` platform for
`compileSdk = 35`), not a repo defect. With the SDK platform installed, `lintDebug`,
`testDebugUnitTest`, Paparazzi verify/record, and `assembleDebug`/`assembleRelease` all run.

What now exists:

- **Unit tests** (`app/src/test`): the pure tile-state mapping (`BluetoothHelperMappingTest`)
  and the A2DP/Headset profile-proxy state machine (`ProfileProxySessionTest`), covering the
  delivered-exactly-once guarantee, the 1.5 s timeout paths, and the headset-only device-name
  regression.
- **Screenshot tests**: Paparazzi renders of the setup screen in every state, light and dark.
  Golden images are committed under `app/src/test/snapshots/images/` (generated reports under
  `app/build/reports/paparazzi/` are gitignored) and verified in CI and locally.
- **CI**: pull requests and pushes to `main` run lint, the unit/screenshot tests, and a debug
  build (`.github/workflows/ci.yml`).

What is still *not* covered: there are no instrumented (`androidTest`) tests, and anything that
needs real Bluetooth hardware — the `targetSdk 32` compat layer itself, headset-only device
names, the permission-denied flow, tile long-press, and refresh coalescing — remains unverified
until exercised on devices (table below).

## 2. S3 — The QS shade never collapses after a successful tap

`startActivityAndCollapse(Intent)` throws `UnsupportedOperationException` on API 34+, and AOSP has
no collapse-without-launching overload. **No fix available.** Left deliberately; the two paths that
must launch an activity do collapse.

## 3. S2 — Profile-proxy churn has no fast path

Refreshes are now debounced by 150 ms and the tile registers no receiver of its own, so a burst of
broadcasts costs one proxy round trip. What is still missing is a cheap pre-check: when no profile
is connected, `queryConnectedDevice` returns early, but it still opens a proxy for each *connected*
profile to read a device name, with no caching across refreshes. On a device churning ACL
connections this is still more binder traffic than a QS tile needs.

---

## Decisions that look like bugs

Each of these was mistaken for a defect at least once and deliberately kept. Please do not
"correct" them.

**An unreadable adapter reports `Unavailable`, not `Off`.** `readAdapterState` / `readIsEnabled`
return `null` for *unknown*. Mapping that to a disabled state asserts a specific false fact.

**…but the tile state stays `Tile.STATE_INACTIVE`, not `STATE_UNAVAILABLE`.** SystemUI does not
dispatch clicks to an unavailable tile, so reporting `STATE_UNAVAILABLE` makes the tile permanently
inert and blocks the permission setup flow. The `Tile` state and the `BluetoothCondition` are
separate decisions, and only the former is deliberately optimistic.

**CI never generates a signing key.** Failing the job beats publishing an APK that no user can
upgrade over, because a key minted per run is unrecoverable.

**The tile registers no `BroadcastReceiver`.** `BluetoothStateReceiver` is declared once in the
manifest and routes every event through `requestListeningState`. A second registration would
receive the same broadcasts and refresh again.

---

## Tested-on records

This table is the single record of real-device verification. Please use the bug-report issue
template fields (device model, Android version, OEM/skin, app version) and add a row here
whenever a device is tested.

| Device | Android | OEM / skin | App version | Result |
| --- | --- | --- | --- | --- |
| Moto G64 5G | Android 15 | Motorola (near-stock Hello UI) | v1.0.2, plus unreleased debug builds (2026-12-05 and 2026-12-18) | Installs, launches, and one-tap toggles Bluetooth; rapid enable→disable settles correctly with no state flicker; connected device name and battery % shown (battery broadcast delivered on this device); connected laptop shows `Audio` subtitle and laptop + earbuds shows `2 devices` matching the stock tile (2026-12-18 debug build) |

The v1.0.2 result validates the released artifact; the 2026-12-05 debug builds additionally
validate the rapid-toggle enforcement, anti-flicker suppression, and connected name + battery
display on the same device. Other post-v1.0.2 changes remain unvalidated until re-tested.

## Not yet verified on hardware

Everything below remains open until each area is exercised on a real device:

| Area | Why |
| --- | --- |
| The `targetSdk 32` compat layer (other devices) | Core premise confirmed working without a dialog on the Moto G64 5G / Android 15 above (including rapid toggles and connected-device display). Still open across other OEMs, Android 14 and 16+, and future OS releases, where the compatibility path may be removed. |
| Headset-only device names | Needs an HFP-only pairing. The self-inflicted-`onServiceDisconnected` race is fixed but untested. |
| Permission-denied path | The first-launch crash fix needs a session with `BLUETOOTH_CONNECT` revoked. |
| Tile long-press | Needs the tile in Quick Settings, to confirm the `BIND_QUICK_SETTINGS_TILE` guard did not block SystemUI. |
| Refresh coalescing | Needs a device that churns ACL connections, to confirm the tile still tracks state. |
# Journey

Why this project exists, how it works, and what is still unproven.

---

## The problem

Android 13 (API 33) began restricting `BluetoothAdapter.enable()` and `disable()` for apps targeting
API 33 and above. Android 14 and 15 enforce it. The call returns `false` and does nothing.

Separately, Google redesigned the stock Bluetooth tile into a multi-step floating bottom sheet, so a
single tap no longer toggles anything. On a modern phone, turning Bluetooth off takes two taps.

The result is that "tap once in the shade to toggle Bluetooth" stopped being possible, and there is
no supported way to get it back.

---

## The mechanism

The workaround is a backward-compatibility path. Apps targeting API 32 and below are not subject to
the restriction, so `enable()` and `disable()` still take effect directly, with no system dialog.

This project was built around holding `targetSdk = 32` deliberately:

```kotlin
targetSdk = 32
```

The idea was taken from inspecting MacroDroid's Connectivity Helper, which does exactly this. It is
not a workaround for a bug in this app. It is the mechanism.

`compileSdk` stays at 35, so the app builds against the Android 15 SDK and uses current APIs. Only
the target is held back.

---

## What that costs

### Play Store is not available

Google Play requires new apps and app updates to target **API 36** (Android 16) as of August 31
2026, per the official [target API level requirement](https://developer.android.com/google/play/requirements/target-sdk).
This app targets 32. Uploads are rejected.

There is an extension process that pushes the deadline to November 1 2026, but it delays the
requirement rather than lowering it. The only standing exemption is for permanently private apps
restricted to a single organisation.

So the two goals are mutually exclusive:

| | targetSdk 32 | targetSdk 36 |
| --- | --- | --- |
| One-tap toggle | works | multi-step prompt |
| Play Store | rejected | accepted |

Raising the target to reach Play would remove the exact behaviour the app exists to provide.
**The trade has been made deliberately in favour of the tile.** Distribution is GitHub Releases and
sideloading, which also suits an app that ships with no launcher icon on purpose.

If you ever want a Play listing, that is a different app: raise the target, accept the system
prompt, and lean on the tile for device names and status instead of for the toggle.

### targetSdk 32 is a compatibility layer

Behaviour below the target level is exactly that: a compatibility layer. It can change without
notice across Android versions, and Google has deprecated it repeatedly.

**Whether `enable()` and `disable()` still work this way on Android 14 and 15 has never been
verified on a physical device.** The README presents this as established fact. It is not. It is the
app's central assumption, and it is the first thing to check on real hardware.

---

## How it works

### The tile

`BluetoothTileService` is a `TileService`. One tap calls `enable()` or `disable()` directly. The
subtitle is one of four values: `Off`, `On`, `Connecting…`, or the connected device's name.

| Subtitle | Tile state | Meaning |
| --- | --- | --- |
| `Off` | `STATE_INACTIVE` | Adapter off or turning off |
| `On` | `STATE_ACTIVE` | Adapter on, nothing connected |
| `Connecting…` | `STATE_ACTIVE` | Adapter turning on, or a profile connecting |
| `<Device Name>` | `STATE_ACTIVE` | A profile is connected |
| `Unavailable` | `STATE_UNAVAILABLE` | The adapter state could not be read |

The fifth row exists because of a bug. Reporting "Off" when the state is merely unreadable is a
false statement about the user's device, so it reports its own ignorance instead.

The update is optimistic: the tile flips immediately, then re-reads the adapter shortly after. If
the radio refused the request, the correction lands and the tile stops lying.

### Device names

`BluetoothHelper` opens an A2DP profile proxy, and falls back to a Headset proxy when A2DP is
connected but reports no device. Connected device names come from `proxy.connectedDevices`.

This is where the subtlest bug lived. Closing the A2DP proxy fires `onServiceDisconnected` for it.
The original code treated that disconnect as an answer, resolved the callback with a null name, and
then discarded the real Headset result that arrived a moment later.

The net effect was that **every headset-only device showed `On` instead of its name** — car head
units, many headsets, some fitness trackers. The code had two proxies competing for one boolean
flag. They are now tracked separately, and a disconnect of a proxy we deliberately closed is
recognised as self-inflicted rather than as a result.

There is also a 1.5 second timeout. Previously, if a profile request was refused without throwing,
no callback fired at all and the tile silently stopped updating.

### Permissions

`BLUETOOTH_CONNECT` is required on API 31+. Without it, `getState()`, `isEnabled()`, `getName()`
and `getAddress()` all throw `SecurityException`.

The original code read `isEnabled` from `onResume()` without checking, which meant **the app crashed
on every launch on Android 12 and up**, before the user was ever asked. A permission card existed
to handle the denied state, but the app never reached it.

Everything now reads through helpers that return `null` when the state is unreadable, and every
fallback is guarded, including `getAddress()`, which needs the same permission that caused the
original `catch` to fire in the first place.

### Setup UI

There is no launcher icon. The app is reached by tapping the tile, or from system settings. The
Compose screen under `ui/` is first-run setup: grant the permission, add the tile, confirm the
state. Most users open it once.

---

## Things the first review got wrong

A bug review produced a 30-item report, most of which has since been fixed. Two of its claims did
not survive checking against the AOSP platform manifest:

- **ACL broadcasts cannot reach the manifest receiver.** Wrong. All six actions are on Android's
  implicit broadcast exception list, so a manifest receiver does receive them on API 26 and up.
- **The exported receiver is spoofable.** Overstated. All six are `protected-broadcast` entries, so
  no third-party app can send them.

The review also rated the first-launch crash as an edge case. It was called out as an edge case
because `updateState()` runs from `onResume()`, which makes it a guaranteed crash on every launch.

---

## Open questions

Honest list of what is not settled:

1. **Does the compat layer still work on Android 14 and 15?** Everything depends on this. Unverified.
2. **Does it work on Samsung, Xiaomi, and other heavily modified Android builds?** The mechanism is
   a platform compatibility layer; OEM builds may diverge. Untested.
3. **The shade does not collapse after a successful tap.** `startActivityAndCollapse(Intent)` throws
   `UnsupportedOperationException` on API 34+, and there is no collapse-only overload. Leaving it.
4. **Removing the tile from Quick Settings makes the app unreachable**, since there is no launcher
   icon by design. A deliberate trade for not cluttering the home screen, but it does trap anyone
   who removes it.
5. **Long-press opens full Bluetooth settings**, not a device list. The stock bottom sheet is a
   private SystemUI component with no public API, so opening settings is the closest honest option.
6. **No external toggle intent.** A broadcast/API for other apps to toggle Bluetooth was considered
   and intentionally not implemented: an exported toggle endpoint would let any app change Bluetooth
   state unless strongly restricted, which is an unnecessary security risk for this app.

---

## Where to go next

If the compat layer turns out not to work on current Android, the app still has value: it reports
Bluetooth state and connected device names on the tile, which do not depend on the target level. The
toggle would become a system dialog. That is a much smaller product, but not nothing.

---

## Update — 5 December 2026

Diary entry. Earlier entries are history and are left unchanged; where they are superseded,
this entry says so explicitly.

- **Launcher icon is back.** Commit `b30a705` restored the launcher icon after the entries
  above were written. The app now declares `LAUNCHER` (and `APPLICATION_PREFERENCES`) in
  `AndroidManifest.xml` and has a launcher icon. Statements above that there is no launcher
  icon, and that removing the tile makes the app unreachable (Open questions #4), are
  superseded: the setup screen is reachable from the launcher and from system app settings
  even with the tile removed.
- **v1.0.2 has been smoke-tested on one real device.** It installs, launches, and toggles
  Bluetooth. That supersedes the "has never been verified on a physical device" wording in
  *What that costs* and Open question #1 — for that one device and that one release. It does
  not settle the compat layer across devices or Android versions. The device model, OS
  version, and OEM are not yet recorded in the docs; they are tracked in the tested-on table
  in `bugs.md`, which is now the single place for that record. Please fill it in.
- **Tile subtitle spec is six states, not four.** In addition to Off / On / Connecting… /
  device name, plus Unavailable for unreadable state, the tile shows "Tap to set up" until
  the Nearby-devices permission is granted (and stays tappable in that state, because
  SystemUI swallows clicks on unavailable tiles).
- **Local verification now works on the maintainer machine.** The build-environment failure
  described in `docs/development.md` and `bugs.md` was an environment gap (missing/unusable
  SDK platform for `compileSdk = 35`), not a repo defect, and is resolved. Builds, lint,
  unit tests, and Paparazzi screenshot tests now run locally and in CI on pull requests.
  Hardware-only behaviours listed in `bugs.md` remain unverified until exercised on devices.

## Update — 5 December 2026 (later the same day)

- **"Connecting…" now means only the adapter turning on.** Earlier entries (including today's)
  describe the subtitle as also covering a profile connecting. On-device testing showed that
  made the tile flicker — On → Connecting… → device name on enable/auto-connect, and in reverse
  on disable — because auto-reconnect attempts flip profile states broadcast-by-broadcast.
  The tile/setup screen now report plain `On` while the adapter is on but no profile is
  connected yet, and show the device name once a profile actually connects (the stock tile
  likewise only names a device once connected; its battery percentage comes from privileged
  SystemUI APIs that are not public, so that part is not replicated). Rapid toggle taps during
  adapter transitions are handled by remembering the tap's desired end-state and enforcing it
  on reconcile once the adapter settles, instead of losing `enable()`/`disable()` calls made
  mid-transition. Hardware verification of these paths is still the maintainer-device testing
  described above.

## Update — 5 December 2026 (stock-tile parity for connected devices)

- **Connected display now mirrors the stock Bluetooth tile:** the tile label becomes the connected
  device's name and the subtitle shows its battery percentage when reported, otherwise
  "Connected". The stock tile gets the percentage from privileged SystemUI APIs
  (`BluetoothDevice.getBatteryLevel()` is `@SystemApi`/`@hide`, as are the
  `ACTION_BATTERY_LEVEL_CHANGED` constants). A sideloaded app cannot call those, so the
  percentage here is best-effort: the app listens for that broadcast by its literal action
  string, caches the last reported level per device while a component is alive, and falls back
  to "Connected" when nothing has been reported. Whether every OEM stack sends that broadcast
  to third-party receivers (and in 0–100 form) is device-dependent and part of the hardware
  verification still owed in `bugs.md`.

## Update — 5 December 2026 (first v1.0.3 release attempt)

- **The first v1.0.3 publish failed:** this repository uses GitHub *immutable releases*, and
  `ncipollo/release-action` creates the published release before uploading assets, which
  immutable releases reject ("Cannot upload assets to an immutable release"). The attempt left
  a published v1.0.3 release with no assets; it was deleted (release + tag) and rebuilt.
  Publishing now creates a **draft** release with all assets attached via the GitHub CLI, then
  publishes it — assets must be in place before an immutable release goes live. Lesson filed
  under "release machinery is environment too": the workflow is only proven once a release
  actually publishes with assets attached.

## Update — 5 December 2026 (v1.0.3 tag name is tombstoned; shipping as v1.0.4)

- **Deleting the failed immutable v1.0.3 release did not free the tag name.** The draft-first
  retry uploaded all assets, but publishing failed with "tag_name was used by an immutable
  release" / "Cannot create ref due to creations being restricted", and manually pushing a
  `v1.0.3` tag was rejected the same way (GH013). A tag name once used by a published immutable
  release stays reserved even after that release and tag are deleted. The stuck draft was
  deleted and this same code ships as **v1.0.4** under a fresh tag name through the draft-first
  workflow. Future failed publishes: fix forward under a new version rather than reusing the
  burned tag name.

## Update — 17 December 2026 (battery % frozen while connected)

- **Connected battery % stayed frozen at its connection-time value** (reported: tile showed 87%
  after ~4 hours while the stock tile showed the device at 13%). Cause: the battery-level
  broadcast is only sent when the level *changes* (plus a reset on disconnect), and the app's
  receivers were dynamically registered inside the tile service and setup activity — alive only
  while the shade is open. Every update while the shade was closed was missed, so reopening the
  shade repainted the tile from a stale cache. The earlier best-effort wording ("caches the last
  reported level per device while a component is alive") describes exactly that limitation and is
  superseded. Fix: a manifest-declared `BluetoothBatteryReceiver` now listens for
  `BATTERY_LEVEL_CHANGED` (the stack sends it with `FLAG_RECEIVER_INCLUDE_BACKGROUND`, so it
  reaches background manifest receivers) and feeds `BluetoothBatteryCache` even with no UI alive;
  levels persist to shared preferences so a process killed between broadcasts keeps the last
  known level, and the cache clears when the adapter turns off. The dynamic receivers remain only
  to repaint a live tile/activity. Still best-effort and OEM-dependent; no hidden API or
  reflection is used.

## Update — 17 December 2026 (connected subtitle profile labels)

- **Connected-device subtitle was wrong when no battery level was known.** A phone connected to a
  laptop showed `Connected` on this tile while the stock Android 15 Bluetooth tile showed `Audio`.
  Reading AOSP `BluetoothTile.getSecondaryLabel`, the stock tile's subtitle order is: battery
  percentage when reported; otherwise the remote device's `BluetoothClass` profile — `Audio`
  (A2DP), `Headset`, `Input` (HID), with hearing aids checked first — and nothing when the class
  maps to none of them. Our earlier "stock-tile parity" entry only implemented the battery branch
  and invented `Connected` as the fallback, so it did not match on devices without battery
  reporting. `BluetoothHelper.connectedProfileFor` now maps `device.bluetoothClass` in the same
  A2DP → HEADSET → HID order and the tile/preview show `Audio`/`Headset`/`Input`; `Connected` is
  kept only as a fallback when the class is unreadable or matches none (AOSP leaves the subtitle
  blank there). Still not replicated: the stock tile's multi-device "%d devices" subtitle and
  hearing-aid detection (the public `isHearingAidDevice` API is not available to a sideloaded
  app), and devices that only expose profiles outside A2DP/HEADSET are still not discovered.

## Update — 18 December 2026 (multiple connected devices)

- **Two connected devices (laptop + earbuds) now show the stock tile's `2 devices` subtitle.**
  AOSP `BluetoothTile` calls `getConnectedDeviceName()` (which returns null unless exactly one
  device is connected, leaving the label as `Bluetooth`) and `getSecondaryLabel` returns the
  plural `<n> devices` before checking battery/profile whenever more than one device is
  connected. Our query stopped at the first device from the A2DP proxy and closed it without
  asking HEADSET, so a second device was invisible. `ProfileProxySession` now always queries
  both A2DP and HEADSET and combines the results, deduplicated by device address; one device
  keeps the device-name label + battery/profile subtitle, multiple devices render the
  `Bluetooth` label + `<n> devices` subtitle with the connected icon on both the tile and the
  in-app preview (plus a `N devices connected` hero line). Counts are still limited to devices
  exposed by the public A2DP/HEADSET proxies (no HID/BLE/LE Audio), so an HID-only second
  device would not be counted.
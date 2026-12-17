# Agent notes

- **No external toggle API.** No public broadcast/service/activity intent letting other apps toggle Bluetooth (exported endpoint = security risk). Control stays in tile/UI flows.
- **`docs/journey.md` is an append-only diary.** Never rewrite/delete entries; append dated updates that supersede explicitly.
- **`targetSdk = 32` is load-bearing.** Never raise to 33+ (kills the one-tap compat toggle). `compileSdk` is separate and may move.
- **State is the `BluetoothCondition` enum, never display strings** (a device may be named "On"). `null` adapter read = unknown, never "off".
- **Condition ≠ Tile state:** `UNAVAILABLE` → `STATE_INACTIVE`, except no-radio → `STATE_UNAVAILABLE`. (SystemUI swallows clicks on unavailable tiles → inert tile.)
- **No receiver in the tile service.** Only the manifest `BluetoothStateReceiver` → `requestListeningState`.
- **Signing fails closed.** Missing CI secrets must fail the release; never generate a per-run key (unupgradeable APKs).
- **Paparazzi goldens are committed** (`app/src/test/snapshots/images/`): after UI changes run `recordPaparazziDebug` and commit PNGs. HTML reports under `app/build/` are gitignored.
- **Device battery % is best-effort only** via the `BATTERY_LEVEL_CHANGED` broadcast (no public query API). Don't use reflection on hidden `getBatteryLevel()`; unknown level falls back to the device-class profile subtitle (`Audio` / `Headset` / `Input`, mirroring AOSP `BluetoothTile.getSecondaryLabel`), then `Connected` if the class is unreadable/unrecognised. The manifest `BluetoothBatteryReceiver` (not just the per-component dynamic receivers) must keep observing it, since the stack only broadcasts on change; the cache persists to prefs and clears on radio off.

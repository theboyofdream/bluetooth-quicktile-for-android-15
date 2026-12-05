# Screenshots

Every state of the setup screen, in light and dark theme. These images are copies of the
Paparazzi golden files in [`app/src/test/snapshots/images/`](../../app/src/test/snapshots/images/),
renamed for readability (`light/` and `dark/` subfolders, hyphenated filenames).

To regenerate after a UI change, run:

```powershell
.\gradlew.bat recordPaparazziDebug
```

then copy the updated goldens into this folder with the same names. (The goldens themselves
stay committed in `app/src/test/snapshots/images/` — CI verifies renders against them. The
generated Paparazzi HTML report under `app/build/reports/paparazzi/` is gitignored output.)

| State | Light | Dark |
| --- | --- | --- |
| Permission denied (first run) | <img src="light/permission-denied.png" width="250" alt="Permission denied, light theme"> | <img src="dark/permission-denied.png" width="250" alt="Permission denied, dark theme"> |
| Permission blocked (must open settings) | <img src="light/permission-blocked.png" width="250" alt="Permission blocked, light theme"> | <img src="dark/permission-blocked.png" width="250" alt="Permission blocked, dark theme"> |
| Bluetooth off | <img src="light/bluetooth-off.png" width="250" alt="Bluetooth off, light theme"> | <img src="dark/bluetooth-off.png" width="250" alt="Bluetooth off, dark theme"> |
| Bluetooth on, nothing connected | <img src="light/bluetooth-on.png" width="250" alt="Bluetooth on, light theme"> | <img src="dark/bluetooth-on.png" width="250" alt="Bluetooth on, dark theme"> |
| Bluetooth connecting | <img src="light/bluetooth-connecting.png" width="250" alt="Bluetooth connecting, light theme"> | <img src="dark/bluetooth-connecting.png" width="250" alt="Bluetooth connecting, dark theme"> |
| Connected to a device | <img src="light/bluetooth-connected.png" width="250" alt="Connected to a device, light theme"> | <img src="dark/bluetooth-connected.png" width="250" alt="Connected to a device, dark theme"> |
| Bluetooth unavailable / unreadable | <img src="light/bluetooth-unavailable.png" width="250" alt="Bluetooth unavailable, light theme"> | <img src="dark/bluetooth-unavailable.png" width="250" alt="Bluetooth unavailable, dark theme"> |

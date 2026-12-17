package com.bluetoothquicktile.app.ui

import androidx.compose.material3.SnackbarHostState
import app.cash.paparazzi.DeviceConfig
import com.android.resources.NightMode
import app.cash.paparazzi.Paparazzi
import com.bluetoothquicktile.app.BluetoothHelper
import com.bluetoothquicktile.app.BluetoothHelper.BluetoothCondition
import com.bluetoothquicktile.app.ui.theme.BluetoothQuickTileTheme
import org.junit.Rule
import org.junit.Test

/**
 * Renders every meaningful MainScreen state as a Paparazzi snapshot.
 *
 * Light and dark are separate classes because the night mode is a rule-level setting
 * (DeviceConfig.nightMode in Paparazzi 1.3.x): MainScreen reads isSystemInDarkTheme() for the
 * permission-card accents, so the system night mode must match the colorScheme passed to
 * BluetoothQuickTileTheme.
 */
private fun renderScreen(
    paparazzi: Paparazzi,
    name: String,
    darkTheme: Boolean,
    condition: BluetoothCondition,
    permissionState: PermissionUiState,
    connectedDeviceName: String? = null,
    connectedBatteryLevel: Int? = null,
    connectedProfile: BluetoothHelper.ConnectedProfile? = null,
    connectedDeviceCount: Int = 0
) {
    paparazzi.snapshot(name = name) {
        BluetoothQuickTileTheme(darkTheme = darkTheme, dynamicColor = false) {
            MainScreen(
                condition = condition,
                connectedDeviceName = connectedDeviceName,
                systemPermissionState = permissionState,
                connectedBatteryLevel = connectedBatteryLevel,
                connectedProfile = connectedProfile,
                connectedDeviceCount = connectedDeviceCount,
                onToggleBluetooth = {},
                onRequestPermission = {},
                onOpenBluetoothSettings = {},
                onOpenAppSettings = {},
                onAddTileToQuickSettings = {},
                onOpenGitHub = {},
                snackbarHostState = SnackbarHostState()
            )
        }
    }
}

class MainScreenLightScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NOTNIGHT),
        showSystemUi = false
    )

    @Test
    fun permissionDenied() = renderScreen(
        paparazzi, "light_permission_denied", false,
        BluetoothCondition.UNAVAILABLE, PermissionUiState.DENIED
    )

    @Test
    fun permissionBlocked() = renderScreen(
        paparazzi, "light_permission_blocked", false,
        BluetoothCondition.UNAVAILABLE, PermissionUiState.BLOCKED
    )

    @Test
    fun bluetoothOff() = renderScreen(
        paparazzi, "light_bluetooth_off", false,
        BluetoothCondition.OFF, PermissionUiState.GRANTED
    )

    @Test
    fun bluetoothOn() = renderScreen(
        paparazzi, "light_bluetooth_on", false,
        BluetoothCondition.ON, PermissionUiState.GRANTED
    )

    @Test
    fun bluetoothConnecting() = renderScreen(
        paparazzi, "light_bluetooth_connecting", false,
        BluetoothCondition.CONNECTING, PermissionUiState.GRANTED
    )

    @Test
    fun bluetoothConnected() = renderScreen(
        paparazzi, "light_bluetooth_connected", false,
        BluetoothCondition.CONNECTED, PermissionUiState.GRANTED, "Pixel Buds Pro", 90
    )

    @Test
    fun bluetoothConnectedAudioProfile() = renderScreen(
        paparazzi, "light_bluetooth_connected_audio", false,
        BluetoothCondition.CONNECTED, PermissionUiState.GRANTED,
        connectedDeviceName = "Laptop",
        connectedProfile = BluetoothHelper.ConnectedProfile.AUDIO
    )

    @Test
    fun bluetoothConnectedMultipleDevices() = renderScreen(
        paparazzi, "light_bluetooth_connected_multiple", false,
        BluetoothCondition.CONNECTED, PermissionUiState.GRANTED,
        connectedDeviceCount = 2
    )

    @Test
    fun bluetoothUnavailable() = renderScreen(
        paparazzi, "light_bluetooth_unavailable", false,
        BluetoothCondition.UNAVAILABLE, PermissionUiState.GRANTED
    )
}

class MainScreenDarkScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT),
        showSystemUi = false
    )

    @Test
    fun permissionDenied() = renderScreen(
        paparazzi, "dark_permission_denied", true,
        BluetoothCondition.UNAVAILABLE, PermissionUiState.DENIED
    )

    @Test
    fun permissionBlocked() = renderScreen(
        paparazzi, "dark_permission_blocked", true,
        BluetoothCondition.UNAVAILABLE, PermissionUiState.BLOCKED
    )

    @Test
    fun bluetoothOff() = renderScreen(
        paparazzi, "dark_bluetooth_off", true,
        BluetoothCondition.OFF, PermissionUiState.GRANTED
    )

    @Test
    fun bluetoothOn() = renderScreen(
        paparazzi, "dark_bluetooth_on", true,
        BluetoothCondition.ON, PermissionUiState.GRANTED
    )

    @Test
    fun bluetoothConnecting() = renderScreen(
        paparazzi, "dark_bluetooth_connecting", true,
        BluetoothCondition.CONNECTING, PermissionUiState.GRANTED
    )

    @Test
    fun bluetoothConnected() = renderScreen(
        paparazzi, "dark_bluetooth_connected", true,
        BluetoothCondition.CONNECTED, PermissionUiState.GRANTED, "Pixel Buds Pro", 90
    )

    @Test
    fun bluetoothConnectedAudioProfile() = renderScreen(
        paparazzi, "dark_bluetooth_connected_audio", true,
        BluetoothCondition.CONNECTED, PermissionUiState.GRANTED,
        connectedDeviceName = "Laptop",
        connectedProfile = BluetoothHelper.ConnectedProfile.AUDIO
    )

    @Test
    fun bluetoothConnectedMultipleDevices() = renderScreen(
        paparazzi, "dark_bluetooth_connected_multiple", true,
        BluetoothCondition.CONNECTED, PermissionUiState.GRANTED,
        connectedDeviceCount = 2
    )

    @Test
    fun bluetoothUnavailable() = renderScreen(
        paparazzi, "dark_bluetooth_unavailable", true,
        BluetoothCondition.UNAVAILABLE, PermissionUiState.GRANTED
    )
}

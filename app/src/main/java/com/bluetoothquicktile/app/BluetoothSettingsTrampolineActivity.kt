package com.bluetoothquicktile.app

import android.app.Activity
import android.os.Bundle
import android.util.Log

/**
 * Trampoline Activity triggered when the user long-presses the Bluetooth Quick Settings tile.
 *
 * SystemUI routes QS tile long-press events via the ACTION_QS_TILE_PREFERENCES intent.
 * This activity handles the intent transparently and immediately redirects to the system
 * Bluetooth settings page where all Bluetooth and BLE devices are listed.
 */
class BluetoothSettingsTrampolineActivity : Activity() {

    companion object {
        private const val TAG = "BluetoothSettingsTrampoline"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!BluetoothHelper.openBluetoothSettings(this)) {
            // Nothing resolved. Close immediately rather than leaving a blank translucent
            // activity on screen.
            Log.e(TAG, "No Bluetooth settings screen available on this device")
        }

        // Finish immediately so this trampoline activity leaves no trace in back stack
        finish()
    }
}
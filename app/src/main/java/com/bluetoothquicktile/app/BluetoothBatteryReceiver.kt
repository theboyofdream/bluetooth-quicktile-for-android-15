package com.bluetoothquicktile.app

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Manifest-registered receiver that keeps [BluetoothBatteryCache] current with no UI component
 * alive.
 *
 * The Bluetooth stack sends the battery-level broadcast only when a device's level changes (and
 * on disconnect), with `FLAG_RECEIVER_INCLUDE_BACKGROUND` — so, unlike ordinary implicit
 * broadcasts, it reaches a manifest receiver even when the app process is in the background. The
 * dynamic receivers in [BluetoothTileService] and [MainActivity] only live as long as those
 * components, which is why a level could sit frozen at its connection-time value for hours while
 * the shade was closed; this receiver sees every update meanwhile.
 *
 * Adapter `STATE_CHANGED` (turning off / off) clears cached levels, so a device's last percentage
 * cannot survive a radio off/on cycle that never delivered its per-device reset broadcast.
 */
class BluetoothBatteryReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BluetoothBatteryReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        BluetoothBatteryCache.init(context)
        when (intent.action) {
            BluetoothBatteryCache.ACTION_BATTERY_LEVEL_CHANGED -> {
                val handled = BluetoothBatteryCache.handleBatteryBroadcast(intent)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Battery level broadcast handled=$handled")
                }
            }

            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
                if (state == BluetoothAdapter.STATE_OFF ||
                    state == BluetoothAdapter.STATE_TURNING_OFF
                ) {
                    BluetoothBatteryCache.clearAll()
                }
            }
        }
    }
}

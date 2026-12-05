package com.bluetoothquicktile.app

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

/**
 * Best-effort cache of connected-device battery levels, from the Bluetooth stack's
 * battery-level-changed broadcast.
 *
 * There is no public API to query a connected device's battery (`BluetoothDevice.getBatteryLevel()`
 * and the `ACTION_BATTERY_LEVEL_CHANGED`/`EXTRA_BATTERY_LEVEL` constants are `@SystemApi`/`@hide` —
 * stock SystemUI is privileged and can use them, a sideloaded app cannot). The broadcast itself,
 * however, is delivered to any registered receiver by action string, with `EXTRA_BATTERY_LEVEL`
 * as a percentage (0–100; −1 unknown, −100 Bluetooth off). So this cache listens for it while a
 * component is alive and remembers the last level per device address. Levels are only as fresh
 * as the last broadcast seen while registered; unknown/out-of-range values are dropped, and
 * callers fall back to a plain "Connected" subtitle when no level is cached.
 *
 * The receiver is registered EXPORTED because the sender is the Bluetooth system app, not this
 * app; the worst a spoofed broadcast can do is change a displayed percentage.
 */
object BluetoothBatteryCache {

    // @hide in AOSP (BluetoothDevice.ACTION_BATTERY_LEVEL_CHANGED / EXTRA_BATTERY_LEVEL),
    // matched by literal string — see class KDoc.
    private const val ACTION_BATTERY_LEVEL_CHANGED =
        "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY_LEVEL =
        "android.bluetooth.device.extra.BATTERY_LEVEL"

    private val levelsByAddress = mutableMapOf<String, Int>()

    /** Last reported percentage for [address], or null when unknown/not reported. */
    @Synchronized
    fun get(address: String?): Int? = address?.let { levelsByAddress[it] }

    /** Records [level] for [address]; out-of-range sentinels (−1 unknown, −100 BT off) clear it. */
    @Synchronized
    fun put(address: String, level: Int) {
        if (level in 0..100) {
            levelsByAddress[address] = level
        } else {
            levelsByAddress.remove(address)
        }
    }

    /** Creates (but does not register) a receiver that caches levels and invokes [onBatteryChanged]. */
    fun createReceiver(onBatteryChanged: () -> Unit = {}): BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                intent ?: return
                @Suppress("DEPRECATION")
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    ?: return
                val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                put(device.address, level)
                onBatteryChanged()
            }
        }

    /**
     * Registers a receiver on [context] (the caller unregisters with the same instance/context
     * via [unregister]). [onBatteryChanged] runs on the main thread after each update.
     */
    fun register(context: Context, onBatteryChanged: () -> Unit = {}): BroadcastReceiver {
        val receiver = createReceiver(onBatteryChanged)
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_BATTERY_LEVEL_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
        return receiver
    }

    /** Unregisters [receiver] from [context]; ignores receivers that were never registered. */
    fun unregister(context: Context, receiver: BroadcastReceiver) {
        try {
            context.unregisterReceiver(receiver)
        } catch (e: IllegalArgumentException) {
            // Not registered (already unregistered or registration raced) — nothing to do.
        }
    }
}

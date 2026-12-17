package com.bluetoothquicktile.app

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import androidx.core.content.ContextCompat

/**
 * Best-effort cache of connected-device battery levels, from the Bluetooth stack's
 * battery-level-changed broadcast.
 *
 * There is no public API to query a connected device's battery (`BluetoothDevice.getBatteryLevel()`
 * and the `ACTION_BATTERY_LEVEL_CHANGED`/`EXTRA_BATTERY_LEVEL` constants are `@SystemApi`/`@hide` —
 * stock SystemUI is privileged and can use them, a sideloaded app cannot). The broadcast itself,
 * however, is delivered to any registered receiver by action string, with `EXTRA_BATTERY_LEVEL`
 * as a percentage (0–100; −1 unknown, −100 Bluetooth off). So this cache listens for it and
 * remembers the last level per device address. Levels are only as fresh as the last broadcast
 * seen; unknown/out-of-range values are dropped, and callers fall back to a plain "Connected"
 * subtitle when no level is cached.
 *
 * The broadcast is only sent when the level *changes* (and on disconnect), so a receiver that
 * exists only while a UI component is alive (tile shade open, setup screen in foreground) misses
 * every update in between and shows a stale percentage for hours. The stack sends this broadcast
 * with `FLAG_RECEIVER_INCLUDE_BACKGROUND`, which lets the manifest-declared
 * [BluetoothBatteryReceiver] receive it even while the app process is in the background, so the
 * cache stays current. Levels are also persisted to shared preferences, so a process that was
 * killed in between still reports the last level it saw rather than dropping to "Connected".
 * [BluetoothBatteryReceiver] clears the whole cache when the Bluetooth radio turns off.
 *
 * The receiver is registered EXPORTED because the sender is the Bluetooth system app, not this
 * app; the broadcast is not a protected broadcast, so the worst a spoofed broadcast can do is
 * change a displayed percentage.
 */
object BluetoothBatteryCache {

    private const val PREFS_NAME = "bluetooth_battery_levels"

    // @hide in AOSP (BluetoothDevice.ACTION_BATTERY_LEVEL_CHANGED / EXTRA_BATTERY_LEVEL),
    // matched by literal string — see class KDoc.
    internal const val ACTION_BATTERY_LEVEL_CHANGED =
        "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY_LEVEL =
        "android.bluetooth.device.extra.BATTERY_LEVEL"

    private val levelsByAddress = mutableMapOf<String, Int>()

    /** Persistence backing, once [init] has been called; null in plain unit tests. */
    private var prefs: SharedPreferences? = null

    /**
     * Loads persisted levels and backs the cache with [context]'s shared preferences.
     * Idempotent; called before any read from a component or receiver.
     */
    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val sharedPrefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPrefs.all.forEach { (address, value) ->
            val level = value as? Int ?: return@forEach
            if (level in 0..100 && address !in levelsByAddress) {
                levelsByAddress[address] = level
            }
        }
        prefs = sharedPrefs
    }

    /** Last reported percentage for [address], or null when unknown/not reported. */
    @Synchronized
    fun get(address: String?): Int? = address?.let { levelsByAddress[it] }

    /** Records [level] for [address]; out-of-range sentinels (−1 unknown, −100 BT off) clear it. */
    @Synchronized
    fun put(address: String, level: Int) {
        if (level in 0..100) {
            levelsByAddress[address] = level
            prefs?.edit()?.putInt(address, level)?.apply()
        } else {
            levelsByAddress.remove(address)
            prefs?.edit()?.remove(address)?.apply()
        }
    }

    /** Drops every cached level (and its persisted copy), e.g. when Bluetooth turns off. */
    @Synchronized
    fun clearAll() {
        levelsByAddress.clear()
        prefs?.edit()?.clear()?.apply()
    }

    /**
     * Caches the level carried by a battery-level-changed broadcast. Shared by the manifest
     * [BluetoothBatteryReceiver] and the dynamically registered receivers. Returns true when the
     * broadcast carried a device level that was applied.
     */
    fun handleBatteryBroadcast(intent: Intent?): Boolean {
        intent ?: return false
        @Suppress("DEPRECATION")
        val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            ?: return false
        val address = try {
            device.address
        } catch (e: Exception) {
            // BLUETOOTH_CONNECT revoked or unreadable device: nothing to key the level by.
            null
        } ?: return false
        val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
        put(address, level)
        return true
    }

    /** Creates (but does not register) a receiver that caches levels and invokes [onBatteryChanged]. */
    fun createReceiver(onBatteryChanged: () -> Unit = {}): BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (!handleBatteryBroadcast(intent)) return
                onBatteryChanged()
            }
        }

    /**
     * Registers a receiver on [context] (the caller unregisters with the same instance/context
     * via [unregister]). [onBatteryChanged] runs on the main thread after each update.
     */
    fun register(context: Context, onBatteryChanged: () -> Unit = {}): BroadcastReceiver {
        init(context)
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

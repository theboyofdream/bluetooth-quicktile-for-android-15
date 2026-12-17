package com.bluetoothquicktile.app

import android.bluetooth.BluetoothProfile

/**
 * State machine for one A2DP + Headset profile-proxy query that collects every connected device
 * reported by either profile.
 *
 * Extracted from `BluetoothHelper.queryConnectedDevices` so the event ordering can be unit-tested
 * without Android profile proxies. The semantics:
 *
 * - Both A2DP and HEADSET are queried in order, and their results are combined (the caller
 *   deduplicates devices reported by both proxies).
 * - The result is delivered exactly once; events after delivery are ignored.
 * - A2DP answers first, then the HEADSET fallback is always requested (even when A2DP reported
 *   devices, because a second device may be connected only over HEADSET). Closing the A2DP
 *   proxy fires a self-inflicted `onServiceDisconnected` that must not count as an answer.
 * - A refused HEADSET fallback, or a HEADSET disconnect while awaiting it, delivers whatever
 *   A2DP collected (possibly empty).
 * - A timeout, or a refused initial A2DP request, delivers whatever was collected so far so
 *   callers never hang.
 */
internal class ProfileProxySession<T>(private val onDeliver: (List<T>) -> Unit) {

    private val results = mutableListOf<T>()

    /** True once a result has been delivered; later events are ignored. */
    var delivered: Boolean = false
        private set

    /** True while the HEADSET fallback request is outstanding. */
    var awaitingHeadsetFallback: Boolean = false
        private set

    /**
     * A profile proxy connected. [items] is what that profile reported, if anything.
     * [requestHeadsetFallback] is invoked only for an A2DP proxy, including when it reported
     * devices, and must return whether the HEADSET proxy request was accepted.
     */
    fun onConnected(profile: Int, items: List<T>, requestHeadsetFallback: () -> Boolean) {
        if (delivered) return
        when (profile) {
            BluetoothProfile.A2DP -> {
                results.addAll(items)
                awaitingHeadsetFallback = true
                if (!requestHeadsetFallback()) {
                    awaitingHeadsetFallback = false
                    deliver()
                }
            }

            BluetoothProfile.HEADSET -> {
                results.addAll(items)
                awaitingHeadsetFallback = false
                deliver()
            }

            else -> Unit
        }
    }

    /** A profile proxy disconnected. Only an awaited HEADSET disconnect counts as an answer. */
    fun onDisconnected(profile: Int) {
        // The A2DP disconnect here is self-inflicted since we closed that proxy ourselves.
        if (profile == BluetoothProfile.HEADSET && awaitingHeadsetFallback && !delivered) {
            awaitingHeadsetFallback = false
            deliver()
        }
    }

    /** The proxy timeout expired without a complete answer; deliver whatever was collected. */
    fun onTimeout() = deliver()

    /** The initial proxy request was refused or threw. */
    fun onRequestFailed() = deliver()

    private fun deliver() {
        if (delivered) return
        delivered = true
        onDeliver(results.toList())
    }
}

package com.bluetoothquicktile.app

import android.bluetooth.BluetoothProfile

/**
 * State machine for one A2DP/Headset profile-proxy query.
 *
 * Extracted from `BluetoothHelper.queryConnectedDevice` so the event ordering can be unit-tested
 * without Android profile proxies. The semantics are intentionally identical to the original
 * inline implementation:
 *
 * - The result is delivered exactly once; events after delivery are ignored.
 * - A non-null result (the connected device + its cached battery level, when known) wins
 *   immediately, whichever profile reported it.
 * - A2DP reporting no device is *not* an answer: the HEADSET fallback is requested first,
 *   because closing the A2DP proxy fires a self-inflicted `onServiceDisconnected` that must not
 *   discard the real HEADSET result arriving a moment later.
 * - A HEADSET disconnect while the fallback is outstanding delivers `null`.
 * - A timeout, or a refused proxy request, delivers `null` so callers never hang.
 */
internal class ProfileProxySession<T>(private val onDeliver: (T?) -> Unit) {

    /** True once a result has been delivered; later events are ignored. */
    var delivered: Boolean = false
        private set

    /** True while the HEADSET fallback request is outstanding. */
    var awaitingHeadsetFallback: Boolean = false
        private set

    /**
     * A profile proxy connected. [result] is what it reported, if anything.
     * [requestHeadsetFallback] is invoked only for an A2DP proxy with no result, and must
     * return whether the HEADSET proxy request was accepted.
     */
    fun onConnected(profile: Int, result: T?, requestHeadsetFallback: () -> Boolean) {
        if (delivered) return
        when {
            result != null -> deliver(result)

            profile == BluetoothProfile.A2DP -> {
                // A2DP is connected but reports no device. Ask HEADSET before answering.
                awaitingHeadsetFallback = true
                if (!requestHeadsetFallback()) deliver(null)
            }

            else -> deliver(null)
        }
    }

    /** A profile proxy disconnected. Only an awaited HEADSET disconnect counts as a result. */
    fun onDisconnected(profile: Int) {
        // The A2DP disconnect here is self-inflicted since we closed that proxy ourselves.
        if (profile == BluetoothProfile.HEADSET && awaitingHeadsetFallback) {
            deliver(null)
        }
    }

    /** The proxy timeout expired without a usable answer. */
    fun onTimeout() = deliver(null)

    /** The initial proxy request was refused or threw. */
    fun onRequestFailed() = deliver(null)

    private fun deliver(result: T?) {
        if (delivered) return
        delivered = true
        onDeliver(result)
    }
}

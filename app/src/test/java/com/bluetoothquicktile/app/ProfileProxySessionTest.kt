package com.bluetoothquicktile.app

import android.bluetooth.BluetoothProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [ProfileProxySession], the delivered-exactly-once state machine behind
 * connected-device resolution across the A2DP and HEADSET profile proxies.
 *
 * Headline regressions covered here:
 * - Closing the A2DP proxy fires its `onServiceDisconnected`, and treating that self-inflicted
 *   disconnect as an answer used to discard the real HEADSET result — every headset-only
 *   device showed "On".
 * - Stopping at the first A2DP result hid a second connected device (e.g. laptop + earbuds)
 *   that was only reported by the HEADSET proxy, so the stock-parity "2 devices" subtitle was
 *   impossible to show.
 */
class ProfileProxySessionTest {

    private class Harness {
        val delivered = mutableListOf<List<String>>()
        val session = ProfileProxySession<String> { delivered.add(it) }
    }

    @Test
    fun combinesA2dpAndHeadsetDevicesAndIgnoresLaterEvents() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, listOf("Laptop")) { true }
        // A2DP has answered but HEADSET is still outstanding; nothing delivered yet.
        assertTrue(h.delivered.isEmpty())
        assertTrue(h.session.awaitingHeadsetFallback)

        h.session.onConnected(BluetoothProfile.HEADSET, listOf("Pixel Buds Pro")) { true }
        h.session.onTimeout()
        h.session.onConnected(BluetoothProfile.HEADSET, listOf("Too Late")) { true }

        assertEquals(listOf(listOf("Laptop", "Pixel Buds Pro")), h.delivered)
        assertTrue(h.session.delivered)
    }

    @Test
    fun a2dpAlwaysRequestsHeadsetFallbackEvenWhenItFoundDevices() {
        val h = Harness()
        var headsetRequested = false

        h.session.onConnected(BluetoothProfile.A2DP, listOf("Laptop")) {
            headsetRequested = true
            true
        }

        assertTrue(headsetRequested)
        assertTrue(h.session.awaitingHeadsetFallback)
        assertTrue(h.delivered.isEmpty())
    }

    @Test
    fun a2dpWithoutDeviceFallsBackToHeadsetName() {
        val h = Harness()
        var headsetRequested = false

        h.session.onConnected(BluetoothProfile.A2DP, emptyList()) {
            headsetRequested = true
            true
        }

        // A2DP answered with no device: nothing delivered yet, fallback outstanding.
        assertTrue(headsetRequested)
        assertTrue(h.session.awaitingHeadsetFallback)
        assertTrue(h.delivered.isEmpty())

        // The self-inflicted A2DP disconnect from closing its proxy is not an answer.
        h.session.onDisconnected(BluetoothProfile.A2DP)
        assertTrue(h.delivered.isEmpty())

        h.session.onConnected(BluetoothProfile.HEADSET, listOf("Car Head Unit")) { true }
        assertEquals(listOf(listOf("Car Head Unit")), h.delivered)
    }

    @Test
    fun refusedHeadsetFallbackDeliversA2dpResultsImmediately() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, listOf("Laptop")) { false }
        assertEquals(listOf(listOf("Laptop")), h.delivered)

        // A late HEADSET answer after delivery is ignored.
        h.session.onConnected(BluetoothProfile.HEADSET, listOf("Late Device")) { true }
        assertEquals(listOf(listOf("Laptop")), h.delivered)
    }

    @Test
    fun refusedHeadsetFallbackWithNoA2dpDeviceDeliversEmpty() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, emptyList()) { false }
        assertEquals(listOf(emptyList<String>()), h.delivered)
        assertFalse(h.session.awaitingHeadsetFallback)
    }

    @Test
    fun headsetDisconnectWhileAwaitingDeliversA2dpResults() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, listOf("Laptop")) { true }
        h.session.onDisconnected(BluetoothProfile.HEADSET)

        assertEquals(listOf(listOf("Laptop")), h.delivered)
    }

    @Test
    fun headsetWithoutDeviceDeliversCollectedResultsImmediately() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, listOf("Laptop")) { true }
        h.session.onConnected(BluetoothProfile.HEADSET, emptyList()) { true }

        assertFalse(h.session.awaitingHeadsetFallback)
        assertEquals(listOf(listOf("Laptop")), h.delivered)
    }

    @Test
    fun a2dpDisconnectAloneNeverDelivers() {
        val h = Harness()

        h.session.onDisconnected(BluetoothProfile.A2DP)

        assertTrue(h.delivered.isEmpty())
        assertFalse(h.session.delivered)
    }

    @Test
    fun timeoutDeliversCollectedResultsOnceAndIgnoresLateAnswers() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, listOf("Laptop")) { true }
        h.session.onTimeout()
        h.session.onConnected(BluetoothProfile.HEADSET, listOf("Too Late")) { true }
        h.session.onTimeout()

        assertEquals(listOf(listOf("Laptop")), h.delivered)
    }

    @Test
    fun refusedInitialRequestDeliversEmptyOnce() {
        val h = Harness()

        h.session.onRequestFailed()
        h.session.onConnected(BluetoothProfile.A2DP, listOf("Too Late")) { true }

        assertEquals(listOf(emptyList<String>()), h.delivered)
    }
}

package com.bluetoothquicktile.app

import android.bluetooth.BluetoothProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [ProfileProxySession], the delivered-exactly-once state machine behind
 * connected-device name resolution.
 *
 * Headline regression covered here: closing the A2DP proxy fires its
 * `onServiceDisconnected`, and treating that self-inflicted disconnect as an answer used
 * to discard the real HEADSET result — every headset-only device showed "On".
 */
class ProfileProxySessionTest {

    private class Harness {
        val delivered = mutableListOf<String?>()
        val session = ProfileProxySession<String> { delivered.add(it) }
    }

    @Test
    fun firstDeviceNameWinsAndLaterEventsAreIgnored() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, "Pixel Buds Pro") { true }
        h.session.onConnected(BluetoothProfile.HEADSET, "Other Device") { true }
        h.session.onTimeout()

        assertEquals(listOf("Pixel Buds Pro"), h.delivered)
        assertTrue(h.session.delivered)
    }

    @Test
    fun a2dpWithoutDeviceFallsBackToHeadsetName() {
        val h = Harness()
        var headsetRequested = false

        h.session.onConnected(BluetoothProfile.A2DP, null) {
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

        h.session.onConnected(BluetoothProfile.HEADSET, "Car Head Unit") { true }
        assertEquals(listOf("Car Head Unit"), h.delivered)
    }

    @Test
    fun refusedHeadsetFallbackDeliversNullImmediately() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, null) { false }
        assertEquals(listOf<String?>(null), h.delivered)

        // A late HEADSET answer after delivery is ignored.
        h.session.onConnected(BluetoothProfile.HEADSET, "Late Device") { true }
        assertEquals(listOf<String?>(null), h.delivered)
    }

    @Test
    fun headsetDisconnectWhileAwaitingDeliversNull() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, null) { true }
        h.session.onDisconnected(BluetoothProfile.HEADSET)

        assertEquals(listOf<String?>(null), h.delivered)
    }

    @Test
    fun headsetWithoutDeviceDeliversNullImmediately() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.HEADSET, null) { true }

        assertFalse(h.session.awaitingHeadsetFallback)
        assertEquals(listOf<String?>(null), h.delivered)
    }

    @Test
    fun a2dpDisconnectAloneNeverDelivers() {
        val h = Harness()

        h.session.onDisconnected(BluetoothProfile.A2DP)

        assertTrue(h.delivered.isEmpty())
        assertFalse(h.session.delivered)
    }

    @Test
    fun timeoutDeliversNullOnceAndIgnoresLateAnswers() {
        val h = Harness()

        h.session.onConnected(BluetoothProfile.A2DP, null) { true }
        h.session.onTimeout()
        h.session.onConnected(BluetoothProfile.HEADSET, "Too Late") { true }
        h.session.onTimeout()

        assertEquals(listOf<String?>(null), h.delivered)
    }

    @Test
    fun refusedInitialRequestDeliversNullOnce() {
        val h = Harness()

        h.session.onRequestFailed()
        h.session.onConnected(BluetoothProfile.A2DP, "Too Late") { true }

        assertEquals(listOf<String?>(null), h.delivered)
    }
}

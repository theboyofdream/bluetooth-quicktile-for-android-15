package com.bluetoothquicktile.app

import android.bluetooth.BluetoothAdapter
import android.service.quicksettings.Tile
import com.bluetoothquicktile.app.BluetoothHelper.BluetoothCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the pure condition/subtitle/icon/state mapping in [BluetoothHelper].
 *
 * The regression that matters most: a paired device literally named "On" must never be
 * mistaken for the fixed "On" subtitle, which is why state travels as [BluetoothCondition]
 * and never as a display string.
 */
class BluetoothHelperMappingTest {

    @Test
    fun adapterStatesMapToConditions() {
        assertEquals(
            BluetoothCondition.OFF,
            BluetoothHelper.conditionForAdapterState(BluetoothAdapter.STATE_OFF)
        )
        assertEquals(
            BluetoothCondition.OFF,
            BluetoothHelper.conditionForAdapterState(BluetoothAdapter.STATE_TURNING_OFF)
        )
        assertEquals(
            BluetoothCondition.CONNECTING,
            BluetoothHelper.conditionForAdapterState(BluetoothAdapter.STATE_TURNING_ON)
        )
        assertEquals(
            BluetoothCondition.ON,
            BluetoothHelper.conditionForAdapterState(BluetoothAdapter.STATE_ON)
        )
    }

    @Test
    fun unreadableOrUnknownAdapterStateIsUnavailableNotOff() {
        // null means "could not be read", and any unrecognised state int (e.g. BLE-only
        // states) is likewise unknown. Neither may be reported as OFF.
        assertEquals(
            BluetoothCondition.UNAVAILABLE,
            BluetoothHelper.conditionForAdapterState(null)
        )
        assertEquals(
            BluetoothCondition.UNAVAILABLE,
            BluetoothHelper.conditionForAdapterState(Int.MIN_VALUE)
        )
    }

    @Test
    fun subtitleResourcesMatchConditions() {
        assertEquals(
            R.string.tile_state_unavailable,
            BluetoothHelper.subtitleResFor(BluetoothCondition.UNAVAILABLE)
        )
        assertEquals(
            R.string.tile_state_off,
            BluetoothHelper.subtitleResFor(BluetoothCondition.OFF)
        )
        assertEquals(
            R.string.tile_state_on,
            BluetoothHelper.subtitleResFor(BluetoothCondition.ON)
        )
        assertEquals(
            R.string.tile_state_connecting,
            BluetoothHelper.subtitleResFor(BluetoothCondition.CONNECTING)
        )
        // CONNECTED has no fixed subtitle: the device name is used as the label, and the
        // subtitle comes from battery / device class / "Connected".
        assertNull(BluetoothHelper.subtitleResFor(BluetoothCondition.CONNECTED))
    }

    @Test
    fun connectedProfileSubtitlesMatchStockTileLabels() {
        // AOSP Android 15 BluetoothTile falls back to the device class profile when no battery
        // level is reported: "Audio" (A2DP), "Headset", "Input" (HID), or no profile label.
        assertEquals(
            R.string.tile_state_audio,
            BluetoothHelper.connectedProfileSubtitleRes(
                BluetoothHelper.ConnectedProfile.AUDIO
            )
        )
        assertEquals(
            R.string.tile_state_headset,
            BluetoothHelper.connectedProfileSubtitleRes(
                BluetoothHelper.ConnectedProfile.HEADSET
            )
        )
        assertEquals(
            R.string.tile_state_input,
            BluetoothHelper.connectedProfileSubtitleRes(
                BluetoothHelper.ConnectedProfile.INPUT
            )
        )
        assertNull(BluetoothHelper.connectedProfileSubtitleRes(null))
    }

    @Test
    fun iconsMatchConditions() {
        assertEquals(
            R.drawable.ic_qs_bluetooth_off,
            BluetoothHelper.iconResFor(BluetoothCondition.UNAVAILABLE)
        )
        assertEquals(
            R.drawable.ic_qs_bluetooth_off,
            BluetoothHelper.iconResFor(BluetoothCondition.OFF)
        )
        assertEquals(
            R.drawable.ic_qs_bluetooth,
            BluetoothHelper.iconResFor(BluetoothCondition.ON)
        )
        assertEquals(
            R.drawable.ic_qs_bluetooth,
            BluetoothHelper.iconResFor(BluetoothCondition.CONNECTING)
        )
        assertEquals(
            R.drawable.ic_qs_bluetooth_connected,
            BluetoothHelper.iconResFor(BluetoothCondition.CONNECTED)
        )
    }

    @Test
    fun tileStatesMatchConditions() {
        assertEquals(
            Tile.STATE_INACTIVE,
            BluetoothHelper.tileStateFor(BluetoothCondition.OFF, noRadio = false)
        )
        assertEquals(
            Tile.STATE_ACTIVE,
            BluetoothHelper.tileStateFor(BluetoothCondition.ON, noRadio = false)
        )
        assertEquals(
            Tile.STATE_ACTIVE,
            BluetoothHelper.tileStateFor(BluetoothCondition.CONNECTING, noRadio = false)
        )
        assertEquals(
            Tile.STATE_ACTIVE,
            BluetoothHelper.tileStateFor(BluetoothCondition.CONNECTED, noRadio = false)
        )
    }

    @Test
    fun unavailableTileStateDependsOnReason() {
        // No radio at all: STATE_UNAVAILABLE is honest and nothing can be toggled anyway.
        assertEquals(
            Tile.STATE_UNAVAILABLE,
            BluetoothHelper.tileStateFor(BluetoothCondition.UNAVAILABLE, noRadio = true)
        )
        // Every other UNAVAILABLE reason (permission missing, unreadable state) must stay
        // STATE_INACTIVE: SystemUI does not dispatch clicks to an unavailable tile, which
        // would make the tile permanently inert and block the setup flow.
        assertEquals(
            Tile.STATE_INACTIVE,
            BluetoothHelper.tileStateFor(BluetoothCondition.UNAVAILABLE, noRadio = false)
        )
    }

    @Test
    fun previewSubtitleDiffersOnlyForMissingPermission() {
        // The in-app preview says "Needs permission" where the real tile says
        // "Tap to set up"; with permission granted the preview mirrors the real tile.
        assertEquals(
            R.string.tile_preview_needs_permission,
            BluetoothHelper.tilePreviewSubtitleRes(BluetoothCondition.OFF, permissionGranted = false)
        )
        assertEquals(
            R.string.tile_state_off,
            BluetoothHelper.tilePreviewSubtitleRes(BluetoothCondition.OFF, permissionGranted = true)
        )
        assertEquals(
            R.string.tile_state_unavailable,
            BluetoothHelper.tilePreviewSubtitleRes(
                BluetoothCondition.UNAVAILABLE,
                permissionGranted = true
            )
        )
        // CONNECTED previews show the device name, signalled by a null resource.
        assertNull(
            BluetoothHelper.tilePreviewSubtitleRes(
                BluetoothCondition.CONNECTED,
                permissionGranted = true
            )
        )
    }

    @Test
    fun staleProfileResultDoesNotOverrideAdapterTurningOff() {
        // Regression: a profile query started while Bluetooth was ON lands *after* the
        // user toggled it off. Its captured device result must not resurrect a device
        // name (or Connecting…) over the Off state.
        assertEquals(
            BluetoothCondition.OFF,
            BluetoothHelper.conditionForProfileResult(
                BluetoothAdapter.STATE_OFF,
                connectedDeviceCount = 1
            )
        )
        assertEquals(
            BluetoothCondition.OFF,
            BluetoothHelper.conditionForProfileResult(
                BluetoothAdapter.STATE_TURNING_OFF,
                connectedDeviceCount = 0
            )
        )
    }

    @Test
    fun profileResultRespectsAdapterTurningOnAndUnreadable() {
        assertEquals(
            BluetoothCondition.CONNECTING,
            BluetoothHelper.conditionForProfileResult(
                BluetoothAdapter.STATE_TURNING_ON,
                connectedDeviceCount = 0
            )
        )
        assertEquals(
            BluetoothCondition.UNAVAILABLE,
            BluetoothHelper.conditionForProfileResult(
                null,
                connectedDeviceCount = 1
            )
        )
    }

    @Test
    fun profileResultAppliesOnlyWhileAdapterOn() {
        assertEquals(
            BluetoothCondition.CONNECTED,
            BluetoothHelper.conditionForProfileResult(
                BluetoothAdapter.STATE_ON,
                connectedDeviceCount = 1
            )
        )
        // Multiple connected devices are still CONNECTED (subtitle becomes "<n> devices").
        assertEquals(
            BluetoothCondition.CONNECTED,
            BluetoothHelper.conditionForProfileResult(
                BluetoothAdapter.STATE_ON,
                connectedDeviceCount = 2
            )
        )
        // Adapter ON with no connected device reported yet — including while a device
        // is still auto-connecting — is plain ON. Surfacing profile-connecting as
        // CONNECTING made the tile flicker On → Connecting… → device name (and in
        // reverse on disable); CONNECTING is reserved for adapter TURNING_ON above.
        assertEquals(
            BluetoothCondition.ON,
            BluetoothHelper.conditionForProfileResult(
                BluetoothAdapter.STATE_ON,
                connectedDeviceCount = 0
            )
        )
    }

    @Test
    fun desiredStateActionActsOnlyOnSettledStates() {
        // Settled mismatches act; settled matches are done.
        assertEquals(
            BluetoothHelper.DesiredStateAction.TURN_OFF,
            BluetoothHelper.desiredStateAction(BluetoothAdapter.STATE_ON, desiredEnabled = false)
        )
        assertEquals(
            BluetoothHelper.DesiredStateAction.NONE,
            BluetoothHelper.desiredStateAction(BluetoothAdapter.STATE_ON, desiredEnabled = true)
        )
        assertEquals(
            BluetoothHelper.DesiredStateAction.TURN_ON,
            BluetoothHelper.desiredStateAction(BluetoothAdapter.STATE_OFF, desiredEnabled = true)
        )
        assertEquals(
            BluetoothHelper.DesiredStateAction.NONE,
            BluetoothHelper.desiredStateAction(BluetoothAdapter.STATE_OFF, desiredEnabled = false)
        )
    }

    @Test
    fun desiredStateActionRechecksDuringTransitions() {
        // Rapid on→off taps land here: enable()/disable() mid-transition can be ignored
        // by the stack, so enforcement must wait for the adapter to settle, then act.
        assertEquals(
            BluetoothHelper.DesiredStateAction.RECHECK,
            BluetoothHelper.desiredStateAction(
                BluetoothAdapter.STATE_TURNING_ON,
                desiredEnabled = false
            )
        )
        assertEquals(
            BluetoothHelper.DesiredStateAction.RECHECK,
            BluetoothHelper.desiredStateAction(
                BluetoothAdapter.STATE_TURNING_OFF,
                desiredEnabled = true
            )
        )
        assertEquals(
            BluetoothHelper.DesiredStateAction.RECHECK,
            BluetoothHelper.desiredStateAction(null, desiredEnabled = true)
        )
        assertEquals(
            BluetoothHelper.DesiredStateAction.RECHECK,
            BluetoothHelper.desiredStateAction(
                BluetoothAdapter.STATE_BLE_ON,
                desiredEnabled = false
            )
        )
    }

    @Test
    fun shouldSuppressOnlyConditionsContradictingPendingIntent() {
        // Desired ON (enable tap just made): lagging OFF/UNAVAILABLE reads are transient
        // and suppressed; progress toward ON applies.
        assertTrue(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.OFF, true))
        assertTrue(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.UNAVAILABLE, true))
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.CONNECTING, true))
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.ON, true))
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.CONNECTED, true))

        // Desired OFF (disable tap just made): lagging ON/CONNECTING/connected-name reads
        // are suppressed; OFF applies.
        assertTrue(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.ON, false))
        assertTrue(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.CONNECTING, false))
        assertTrue(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.CONNECTED, false))
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.OFF, false))
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.UNAVAILABLE, false))

        // No pending intent: nothing is ever suppressed.
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.OFF, null))
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.CONNECTED, null))
        assertFalse(BluetoothHelper.shouldSuppressCondition(BluetoothCondition.CONNECTING, null))
    }
}

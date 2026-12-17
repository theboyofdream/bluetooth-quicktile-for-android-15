package com.bluetoothquicktile.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Technical helper providing direct Bluetooth control and profile state resolution on Android 15.
 *
 * Implements the minimum required mechanism as referenced from MacroDroid Connectivity Helper:
 * - Direct enable() and disable() execution via Android's compatibility layer (targetSdk <= 32).
 * - Profile proxy queries for A2DP / Headset to discover connected audio/peripheral device names.
 * - Single-tap toggle avoiding multi-step dialogs.
 */
object BluetoothHelper {

    private const val TAG = "BluetoothHelper"

    /** How long to wait for a Bluetooth profile proxy before giving up and reporting no device. */
    private const val PROFILE_PROXY_TIMEOUT_MS = 1_500L

    /**
     * System settings actions tried in order when opening Bluetooth settings.
     * ACTION_BLUETOOTH_SETTINGS is absent on some devices, and moved on Android 15, so the
     * broader wireless and top-level settings pages act as fallbacks.
     */
    private val BLUETOOTH_SETTINGS_ACTIONS = listOf(
        Settings.ACTION_BLUETOOTH_SETTINGS,
        Settings.ACTION_WIRELESS_SETTINGS,
        Settings.ACTION_SETTINGS
    )

    /**
     * The Bluetooth condition this app is reporting, as a value rather than a display string.
     *
     * Callers switch on this instead of comparing subtitles, so a paired device named "On" or
     * "Connecting..." cannot be mistaken for a fixed state, and translating the subtitles cannot
     * desynchronise the UI from the adapter.
     */
    enum class BluetoothCondition {
        /** No adapter on this device, or its state could not be read at all. */
        UNAVAILABLE,

        /** Adapter is off, or is turning off. */
        OFF,

        /** Adapter is on but no profile is connected and none is connecting. */
        ON,

        /** Adapter is turning on, or a profile is currently connecting. */
        CONNECTING,

        /** One or more profiles are connected; see [TileDisplayInfo.connectedDeviceCount]. */
        CONNECTED
    }

    /**
     * Bluetooth class profile of a connected device, used for the stock tile's fallback subtitle
     * ("Audio", "Headset", "Input") when no battery level has been reported. Mirrors
     * AOSP `BluetoothTile.getSecondaryLabel`'s `BluetoothClass.PROFILE_*` checks.
     */
    enum class ConnectedProfile {
        AUDIO,
        HEADSET,
        INPUT
    }

    data class TileDisplayInfo(
        val label: String,
        val subtitle: String,
        val state: Int,
        val iconRes: Int,
        val condition: BluetoothCondition,
        /** Single connected device's name; null for CONNECTED when multiple devices are connected. */
        val deviceName: String? = null,
        /** Single connected device's last reported battery %; null for multiple devices/unknown. */
        val batteryLevel: Int? = null,
        /** Single connected device's profile class; null for multiple devices/unrecognised. */
        val connectedProfile: ConnectedProfile? = null,
        /** Number of connected devices; 0 unless [BluetoothCondition.CONNECTED]. */
        val connectedDeviceCount: Int = 0
    )

    /** A connected device resolved from a profile proxy: display name, class profile, battery %. */
    data class ConnectedDeviceInfo(
        val name: String,
        val batteryLevel: Int?,
        val profile: ConnectedProfile? = null,
        /** Device address used only to deduplicate the same device across proxies. */
        val address: String? = null
    )

    /**
     * Retrieves the default BluetoothAdapter.
     */
    fun getAdapter(context: Context): BluetoothAdapter? {
        val bluetoothManager = ContextCompat.getSystemService(context, BluetoothManager::class.java)
        return bluetoothManager?.adapter ?: @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()
    }

    /**
     * Checks if BLUETOOTH_CONNECT permission is granted (required on Android 12+ / API 31+).
     */
    fun hasConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Reads [BluetoothAdapter.getState], or returns null when it cannot be read.
     *
     * `getState()` needs BLUETOOTH_CONNECT on API 31+, so this never throws. Callers use null to
     * mean "unknown" and must not treat it as STATE_OFF.
     */
    @SuppressLint("MissingPermission")
    fun readAdapterState(context: Context): Int? {
        if (!hasConnectPermission(context)) return null
        val adapter = getAdapter(context) ?: return null
        return try {
            adapter.state
        } catch (e: Exception) {
            Log.w(TAG, "Error while reading adapter state: ${e.message}")
            null
        }
    }

    /**
     * Reads [BluetoothAdapter.isEnabled], or returns null when it cannot be read.
     *
     * `isEnabled` needs BLUETOOTH_CONNECT on API 31+, so this never throws.
     */
    @SuppressLint("MissingPermission")
    fun readIsEnabled(context: Context): Boolean? {
        if (!hasConnectPermission(context)) return null
        val adapter = getAdapter(context) ?: return null
        return try {
            adapter.isEnabled
        } catch (e: Exception) {
            Log.w(TAG, "Error while reading isEnabled: ${e.message}")
            null
        }
    }

    /**
     * Directly enables Bluetooth.
     * Uses BluetoothAdapter.enable(), which functions directly without user prompt when
     * running in backward compatibility mode.
     */
    @SuppressLint("MissingPermission")
    fun enableBluetooth(context: Context): Boolean {
        if (!hasConnectPermission(context)) return false
        val adapter = getAdapter(context) ?: return false
        return try {
            @Suppress("DEPRECATION")
            adapter.enable()
        } catch (e: Exception) {
            Log.e(TAG, "Error while enabling Bluetooth: ${e.message}")
            false
        }
    }

    /**
     * Directly disables Bluetooth.
     * Uses BluetoothAdapter.disable(), which turns off the radio immediately.
     */
    @SuppressLint("MissingPermission")
    fun disableBluetooth(context: Context): Boolean {
        if (!hasConnectPermission(context)) return false
        val adapter = getAdapter(context) ?: return false
        return try {
            @Suppress("DEPRECATION")
            adapter.disable()
        } catch (e: Exception) {
            Log.e(TAG, "Error while disabling Bluetooth: ${e.message}")
            false
        }
    }

    /**
     * Toggles Bluetooth state directly.
     * Single tap action:
     * - If OFF or TURNING_OFF: enables Bluetooth.
     * - If ON or TURNING_ON or CONNECTED: disables Bluetooth.
     *
     * Returns false when the state could not be read, so a missing permission never reads as
     * "off" and accidentally triggers an enable.
     */
    fun toggleBluetooth(context: Context): Boolean {
        return when (readIsEnabled(context)) {
            true -> disableBluetooth(context)
            false -> enableBluetooth(context)
            null -> {
                Log.w(TAG, "toggleBluetooth: adapter state unknown, not toggling")
                false
            }
        }
    }

    /**
     * Resolves the current tile state, label, subtitle, and icon.
     *
     * The subtitle is one of the four values the tile spec allows: "Off", "On", "Connecting…",
     * or "<Device Name>", plus two setup states. "Tap to set up" is shown while the permission
     * is missing and stays on `STATE_INACTIVE` so the tile remains tappable, because SystemUI
     * swallows clicks on unavailable tiles. "Unavailable" is shown only when there is no
     * Bluetooth radio at all.
     *
     * [onResolved] is always invoked exactly once, on the main thread. When the connected device
     * name cannot be determined within the proxy timeout, it fires with the best-known state
     * rather than never firing, so a tile can never be left showing a stale subtitle.
     */
    fun resolveTileInfo(
        context: Context,
        label: String,
        onResolved: (TileDisplayInfo) -> Unit
    ) {
        val adapter = getAdapter(context)

        if (adapter == null) {
            onResolved(
                buildDisplayInfo(context, label, BluetoothCondition.UNAVAILABLE, noRadio = true)
            )
            return
        }

        if (!hasConnectPermission(context)) {
            // Permission is not yet granted. Do not use STATE_UNAVAILABLE, because Android SystemUI
            // disables click events on unavailable tiles, preventing the user from tapping the tile
            // to launch the permission request in MainActivity.
            onResolved(
                TileDisplayInfo(
                    label = label,
                    subtitle = context.getString(R.string.tile_state_permission_required),
                    state = Tile.STATE_INACTIVE,
                    iconRes = R.drawable.ic_qs_bluetooth_off,
                    condition = BluetoothCondition.UNAVAILABLE
                )
            )
            return
        }

        val state = currentAdapterState(context)

        if (state == null) {
            // The state could not be read. Two separate concerns, deliberately not conflated:
            // the condition must be UNAVAILABLE, because "Off" would be a specific false claim
            // and null means unknown, not off; but the Tile state must stay INACTIVE, because
            // SystemUI does not dispatch clicks to an unavailable tile and the tile would become
            // permanently inert.
            onResolved(
                TileDisplayInfo(
                    label = label,
                    subtitle = context.getString(R.string.tile_state_unavailable),
                    state = Tile.STATE_INACTIVE,
                    iconRes = R.drawable.ic_qs_bluetooth_off,
                    condition = BluetoothCondition.UNAVAILABLE
                )
            )
            return
        }

        when (conditionForAdapterState(state)) {
            BluetoothCondition.OFF ->
                onResolved(buildDisplayInfo(context, label, BluetoothCondition.OFF))

            BluetoothCondition.CONNECTING ->
                onResolved(buildDisplayInfo(context, label, BluetoothCondition.CONNECTING))

            BluetoothCondition.ON -> {
                if (!hasConnectPermission(context)) {
                    onResolved(buildDisplayInfo(context, label, BluetoothCondition.ON))
                    return
                }
                queryConnectedDevices(context, adapter) { connectedDevices ->
                    // The profile query is asynchronous (up to the 1.5s timeout). The radio
                    // may have been toggled off — or started turning on — while it was in
                    // flight, in which case its captured profile result is stale and must
                    // not overwrite the adapter's current state (e.g. showing a device
                    // name while Bluetooth is actually off).
                    val condition = conditionForProfileResult(
                        currentAdapterState(context),
                        connectedDevices.size
                    )
                    onResolved(
                        buildDisplayInfo(
                            context,
                            label,
                            condition,
                            connectedDevices
                        )
                    )
                }
            }

            BluetoothCondition.UNAVAILABLE ->
                // Unrecognised adapter state. Report unknown rather than asserting "off";
                // the tile stays STATE_INACTIVE (see tileStateFor) so it remains tappable.
                onResolved(buildDisplayInfo(context, label, BluetoothCondition.UNAVAILABLE))

            BluetoothCondition.CONNECTED ->
                // Unreachable: conditionForAdapterState never returns CONNECTED.
                onResolved(buildDisplayInfo(context, label, BluetoothCondition.UNAVAILABLE))
        }
    }

    /**
     * Maps a raw [BluetoothAdapter] state to a [BluetoothCondition]. Kept pure (no Android
     * service calls) so the mapping is unit-testable.
     *
     * An unreadable (`null`) or unrecognised state maps to [BluetoothCondition.UNAVAILABLE]:
     * "unknown" must never be reported as a specific false fact such as "off".
     */
    internal fun conditionForAdapterState(state: Int?): BluetoothCondition = when (state) {
        BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF ->
            BluetoothCondition.OFF

        BluetoothAdapter.STATE_TURNING_ON -> BluetoothCondition.CONNECTING

        BluetoothAdapter.STATE_ON -> BluetoothCondition.ON

        else -> BluetoothCondition.UNAVAILABLE
    }

    /**
     * Current raw adapter state for [context]: [readAdapterState], falling back to
     * [readIsEnabled] when the direct read is unavailable. Null only when both are unreadable.
     */
    private fun currentAdapterState(context: Context): Int? {
        readAdapterState(context)?.let { return it }
        return when (readIsEnabled(context)) {
            true -> BluetoothAdapter.STATE_ON
            false -> BluetoothAdapter.STATE_OFF
            null -> null
        }
    }

    /**
     * Condition for an async profile-proxy result, given the adapter state *now* (when the
     * result lands), not the state when the query started. If the adapter is no longer ON,
     * its condition wins and any captured device name is discarded — otherwise a slow query
     * landing after toggle-off would resurrect a stale device name over the correct Off
     * state. Kept pure for unit tests.
     *
     * A profile that is merely *connecting* while the adapter is ON deliberately reports
     * [BluetoothCondition.ON], not CONNECTING: auto-reconnect attempts flip the profile
     * between CONNECTING and CONNECTED broadcast-by-broadcast, and surfacing every flip
     * made the tile flicker On → Connecting… → device name (and in reverse on disable).
     * CONNECTING is reserved for the adapter itself turning on. Like the stock tile, the
     * device's name appears once a profile is actually connected.
     */
    internal fun conditionForProfileResult(
        currentAdapterState: Int?,
        connectedDeviceCount: Int
    ): BluetoothCondition {
        val adapterCondition = conditionForAdapterState(currentAdapterState)
        if (adapterCondition != BluetoothCondition.ON) return adapterCondition
        return if (connectedDeviceCount > 0) BluetoothCondition.CONNECTED else BluetoothCondition.ON
    }

    /**
     * Anti-flicker guard for presentation layers: while a tap's [desiredEnabled]
     * end-state is still pending, conditions contradicting it are transient lag (the
     * adapter-state read can trail the real transition by a broadcast or two) and must
     * not repaint over the optimistic state. Enforcement/reconcile loops clear the
     * desire once the adapter settles, after which the true state applies. Kept pure
     * for unit tests.
     */
    internal fun shouldSuppressCondition(
        condition: BluetoothCondition,
        desiredEnabled: Boolean?
    ): Boolean = when (desiredEnabled) {
        true -> condition == BluetoothCondition.OFF ||
            condition == BluetoothCondition.UNAVAILABLE

        false -> condition == BluetoothCondition.ON ||
            condition == BluetoothCondition.CONNECTING ||
            condition == BluetoothCondition.CONNECTED

        null -> false
    }

    /** Action a reconcile pass should take to reach a desired Bluetooth end-state. */
    internal enum class DesiredStateAction { NONE, TURN_OFF, TURN_ON, RECHECK }

    /**
     * Decides how to reach [desiredEnabled] from the adapter's *current* raw state.
     *
     * Settled states act immediately (ON + desired off → [DesiredStateAction.TURN_OFF];
     * OFF + desired on → [DesiredStateAction.TURN_ON]). Transient states
     * (TURNING_ON/TURNING_OFF, unreadable, BLE-only) return [DesiredStateAction.RECHECK]:
     * calling `enable()`/`disable()` mid-transition is ignored by the stack on some
     * builds — e.g. `disable()` while TURNING_ON does not cancel the turn-on, so a rapid
     * on→off tap pair would lose the off intent unless it is re-issued once settled.
     * Kept pure for unit tests; callers cap the number of RECHECKs.
     */
    internal fun desiredStateAction(
        currentAdapterState: Int?,
        desiredEnabled: Boolean
    ): DesiredStateAction = when (currentAdapterState) {
        BluetoothAdapter.STATE_ON ->
            if (desiredEnabled) DesiredStateAction.NONE else DesiredStateAction.TURN_OFF

        BluetoothAdapter.STATE_OFF ->
            if (desiredEnabled) DesiredStateAction.TURN_ON else DesiredStateAction.NONE

        else -> DesiredStateAction.RECHECK
    }

    /**
     * Subtitle string resource for a [condition], or null for
     * [BluetoothCondition.CONNECTED], whose subtitle is the connected device's name.
     */
    internal fun subtitleResFor(condition: BluetoothCondition): Int? = when (condition) {
        BluetoothCondition.UNAVAILABLE -> R.string.tile_state_unavailable
        BluetoothCondition.OFF -> R.string.tile_state_off
        BluetoothCondition.ON -> R.string.tile_state_on
        BluetoothCondition.CONNECTING -> R.string.tile_state_connecting
        BluetoothCondition.CONNECTED -> null
    }

    /**
     * Subtitle string resource for a connected device's [ConnectedProfile], or null when the
     * device class did not match a known profile. Matches AOSP Android 15 BluetoothTile's
     * profile fallback subtitles ("Audio", "Headset", "Input").
     */
    internal fun connectedProfileSubtitleRes(profile: ConnectedProfile?): Int? = when (profile) {
        ConnectedProfile.AUDIO -> R.string.tile_state_audio
        ConnectedProfile.HEADSET -> R.string.tile_state_headset
        ConnectedProfile.INPUT -> R.string.tile_state_input
        null -> null
    }

    /**
     * Maps a connected device's Bluetooth class to the stock tile's profile subtitle bucket,
     * in the same precedence order as AOSP: A2DP first, then Headset, then HID.
     * Returns null when the class cannot be read or matches none of those profiles.
     *
     * Uses the public-since-API-5 `hasService`/`getDeviceClass`/`getMajorDeviceClass` primitives
     * instead of `BluetoothClass.doesClassMatch` (public only since API 33), mirroring AOSP
     * `BluetoothClass.doesClassMatch`'s matching rules exactly so minSdk 24 stays supported.
     */
    @SuppressLint("MissingPermission")
    internal fun connectedProfileFor(device: BluetoothDevice): ConnectedProfile? {
        val bluetoothClass = try {
            device.bluetoothClass
        } catch (e: Exception) {
            Log.w(TAG, "Could not read device Bluetooth class: ${e.message}")
            null
        } ?: return null
        return try {
            when {
                matchesA2dp(bluetoothClass) -> ConnectedProfile.AUDIO
                matchesHeadset(bluetoothClass) -> ConnectedProfile.HEADSET
                matchesHid(bluetoothClass) -> ConnectedProfile.INPUT
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error matching Bluetooth class profile: ${e.message}")
            null
        }
    }

    private fun matchesA2dp(bluetoothClass: BluetoothClass): Boolean {
        if (bluetoothClass.hasService(BluetoothClass.Service.RENDER)) return true
        return when (bluetoothClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> true
            else -> false
        }
    }

    private fun matchesHeadset(bluetoothClass: BluetoothClass): Boolean {
        if (bluetoothClass.hasService(BluetoothClass.Service.RENDER)) return true
        return when (bluetoothClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> true
            else -> false
        }
    }

    private fun matchesHid(bluetoothClass: BluetoothClass): Boolean =
        bluetoothClass.majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL

    /** QS tile icon resource for a [condition]. */
    internal fun iconResFor(condition: BluetoothCondition): Int = when (condition) {
        BluetoothCondition.UNAVAILABLE, BluetoothCondition.OFF ->
            R.drawable.ic_qs_bluetooth_off

        BluetoothCondition.ON, BluetoothCondition.CONNECTING ->
            R.drawable.ic_qs_bluetooth

        BluetoothCondition.CONNECTED -> R.drawable.ic_qs_bluetooth_connected
    }

    /**
     * QS [Tile] state for a [condition]. [noRadio] distinguishes "there is no Bluetooth
     * hardware" (the only case reported as [Tile.STATE_UNAVAILABLE]) from every other
     * UNAVAILABLE reason, which stays [Tile.STATE_INACTIVE] so SystemUI keeps dispatching
     * clicks and the tile can still launch the setup/permission flow.
     */
    internal fun tileStateFor(condition: BluetoothCondition, noRadio: Boolean): Int =
        when (condition) {
            BluetoothCondition.UNAVAILABLE ->
                if (noRadio) Tile.STATE_UNAVAILABLE else Tile.STATE_INACTIVE

            BluetoothCondition.OFF -> Tile.STATE_INACTIVE

            BluetoothCondition.ON, BluetoothCondition.CONNECTING, BluetoothCondition.CONNECTED ->
                Tile.STATE_ACTIVE
        }

    /**
     * Subtitle resource for the in-app QS tile *preview*, or null when CONNECTED (the preview
     * then shows the battery %, profile, "N devices", or "Connected" subtitle, mirroring the
     * real tile). The preview differs from the real tile in exactly one case: without permission
     * it says "Needs permission" rather than "Tap to set up".
     */
    internal fun tilePreviewSubtitleRes(
        condition: BluetoothCondition,
        permissionGranted: Boolean
    ): Int? = when {
        !permissionGranted -> R.string.tile_preview_needs_permission
        condition == BluetoothCondition.CONNECTED -> null
        else -> subtitleResFor(condition)
    }

    /**
     * Resolves the subtitle, Tile state, and icon for a known [condition].
     *
     * [noRadio] is true only when the device has no Bluetooth adapter at all; see [tileStateFor]
     * for why every other UNAVAILABLE keeps the tile tappable.
     */
    private fun buildDisplayInfo(
        context: Context,
        label: String,
        condition: BluetoothCondition,
        connectedDevices: List<ConnectedDeviceInfo> = emptyList(),
        noRadio: Boolean = false
    ): TileDisplayInfo {
        val connected = condition == BluetoothCondition.CONNECTED
        val count = if (connected) connectedDevices.size else 0
        val multiple = count > 1
        val singleDevice = if (connected && count == 1) connectedDevices.first() else null

        // Stock-tile parity for CONNECTED (AOSP BluetoothTile.getSecondaryLabel):
        // - multiple devices: label stays "Bluetooth", subtitle is "<n> devices";
        // - one device: label is the device name, subtitle is the battery % when reported
        //   (see BluetoothBatteryCache), else the device-class profile ("Audio" / "Headset" /
        //   "Input"), else "Connected" as a fallback when the class is unavailable/unrecognised.
        val subtitle = if (connected) {
            when {
                multiple -> context.resources.getQuantityString(
                    R.plurals.tile_devices_connected,
                    count,
                    count
                )

                else -> singleDevice?.let { device ->
                    device.batteryLevel?.let { context.getString(R.string.tile_battery_level, it) }
                        ?: connectedProfileSubtitleRes(device.profile)?.let { context.getString(it) }
                        ?: context.getString(R.string.tile_state_connected)
                } ?: context.getString(R.string.tile_state_connected)
            }
        } else {
            subtitleResFor(condition)?.let { context.getString(it) }
                ?: context.getString(R.string.tile_state_on)
        }
        return TileDisplayInfo(
            label = if (singleDevice?.name != null) singleDevice.name else label,
            subtitle = subtitle,
            state = tileStateFor(condition, noRadio),
            iconRes = iconResFor(condition),
            condition = condition,
            deviceName = singleDevice?.name,
            batteryLevel = singleDevice?.batteryLevel,
            connectedProfile = singleDevice?.profile,
            connectedDeviceCount = count
        )
    }

    /**
     * Queries connected devices using A2DP and Headset profile proxies and returns their union,
     * deduplicated by device address. This mirrors the stock tile, which counts every connected
     * device across profiles, not just the first one found.
     *
     * Always invokes [callback] exactly once, within [PROFILE_PROXY_TIMEOUT_MS] at the latest.
     *
     * The two proxies are tracked separately. Closing the A2DP proxy fires
     * `onServiceDisconnected` for it, and treating that as an answer would discard the HEADSET
     * result and leave every headset-only device showing "On" instead of its name.
     */
    @SuppressLint("MissingPermission")
    private fun queryConnectedDevices(
        context: Context,
        adapter: BluetoothAdapter,
        callback: (List<ConnectedDeviceInfo>) -> Unit
    ) {
        val a2dpState = try {
            adapter.getProfileConnectionState(BluetoothProfile.A2DP)
        } catch (e: Exception) {
            Log.w(TAG, "A2DP connection state unavailable: ${e.message}")
            BluetoothProfile.STATE_DISCONNECTED
        }

        val headsetState = try {
            adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
        } catch (e: Exception) {
            Log.w(TAG, "Headset connection state unavailable: ${e.message}")
            BluetoothProfile.STATE_DISCONNECTED
        }

        val hasConnectedProfile = a2dpState == BluetoothProfile.STATE_CONNECTED ||
                headsetState == BluetoothProfile.STATE_CONNECTED

        if (!hasConnectedProfile) {
            callback(emptyList())
            return
        }

        val handler = Handler(Looper.getMainLooper())

        // Delivered exactly once via ProfileProxySession. The timeout guarantees the callback
        // fires even when a proxy request is refused or the profile service never responds.
        // The timeout is a per-query runnable, not a shared token: cancelling one query's
        // timeout must not cancel timeouts belonging to other in-flight queries.
        lateinit var session: ProfileProxySession<ConnectedDeviceInfo>
        val timeoutRunnable = Runnable {
            if (!session.delivered) {
                Log.w(TAG, "Profile proxy timed out, reporting devices collected so far")
            }
            session.onTimeout()
        }
        session = ProfileProxySession<ConnectedDeviceInfo> { connected ->
            handler.removeCallbacks(timeoutRunnable)
            callback(connected.distinctBy { it.address ?: it.name })
        }

        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                val connected = try {
                    proxy.connectedDevices.orEmpty().mapNotNull { device ->
                        val name = getDeviceDisplayName(device) ?: return@mapNotNull null
                        val address = try {
                            device.address
                        } catch (e: Exception) {
                            Log.w(TAG, "Could not read device address: ${e.message}")
                            null
                        }
                        ConnectedDeviceInfo(
                            name = name,
                            batteryLevel = BluetoothBatteryCache.get(address),
                            profile = connectedProfileFor(device),
                            address = address
                        )
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Error reading connectedDevices for profile $profile: ${e.message}")
                    emptyList()
                }

                session.onConnected(profile, connected) {
                    try {
                        adapter.getProfileProxy(context, this, BluetoothProfile.HEADSET)
                    } catch (e: Exception) {
                        Log.w(TAG, "HEADSET proxy request failed: ${e.message}")
                        false
                    }
                }

                closeProxyQuietly(adapter, profile, proxy)
            }

            override fun onServiceDisconnected(profile: Int) {
                session.onDisconnected(profile)
            }
        }

        handler.postDelayed(timeoutRunnable, PROFILE_PROXY_TIMEOUT_MS)

        val requested = try {
            adapter.getProfileProxy(context, listener, BluetoothProfile.A2DP)
        } catch (e: Exception) {
            Log.w(TAG, "A2DP proxy request failed: ${e.message}")
            false
        }

        if (!requested) session.onRequestFailed()
    }

    private fun closeProxyQuietly(adapter: BluetoothAdapter, profile: Int, proxy: BluetoothProfile) {
        try {
            adapter.closeProfileProxy(profile, proxy)
        } catch (e: Exception) {
            Log.w(TAG, "Error closing profile proxy $profile: ${e.message}")
        }
    }

    /**
     * Resolves the human-readable name of a BluetoothDevice.
     *
     * Returns null when neither the name, the alias, nor the address can be read. `getName` and
     * `getAddress` both need BLUETOOTH_CONNECT on API 31+, so every fallback is guarded rather
     * than rethrowing the exception being handled.
     */
    @SuppressLint("MissingPermission")
    fun getDeviceDisplayName(device: BluetoothDevice): String? {
        val name = try {
            device.name
        } catch (e: Exception) {
            Log.w(TAG, "Could not read device name: ${e.message}")
            null
        }

        if (!name.isNullOrBlank()) return name

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val alias = try {
                device.alias
            } catch (e: Exception) {
                Log.w(TAG, "Could not read device alias: ${e.message}")
                null
            }
            if (!alias.isNullOrBlank()) return alias
        }

        return try {
            device.address
        } catch (e: Exception) {
            Log.w(TAG, "Could not read device address: ${e.message}")
            null
        }
    }

    /**
     * Opens the system Bluetooth settings screen, trying progressively broader settings
     * actions. Returns false when no settings screen could be opened, so callers can tell the
     * user instead of leaving a button looking broken.
     */
    fun openBluetoothSettings(context: Context): Boolean {
        for (action in BLUETOOTH_SETTINGS_ACTIONS) {
            try {
                context.startActivity(Intent(action).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                })
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Settings action $action unavailable: ${e.message}")
            }
        }
        return false
    }

    /**
     * Create fallback intent for ACTION_REQUEST_ENABLE in case a system prompt is needed.
     */
    fun createEnableIntent(): Intent {
        return Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
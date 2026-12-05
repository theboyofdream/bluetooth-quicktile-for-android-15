package com.bluetoothquicktile.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log

/**
 * Dedicated Bluetooth Quick Settings Tile for Android 15.
 *
 * Implements:
 * 1. Exact subtitles:
 *    - Off
 *    - On
 *    - Connecting…
 *    - <Device Name>
 *    - Tap to set up, shown only until BLUETOOTH_CONNECT is granted
 *    - Unavailable, shown only on a device with no Bluetooth radio
 * 2. Instant single-tap direct toggle without multi-step UI or popup sheets.
 * 3. Real-time updates on adapter and device connection state changes.
 */
class BluetoothTileService : TileService() {

    companion object {
        private const val TAG = "BluetoothTileService"

        /**
         * Delay before re-reading the adapter after a toggle. `enable()` and `disable()` report
         * whether the request was accepted, not whether the radio finished changing, and
         * `ACTION_STATE_CHANGED` can arrive a moment later. Half a second is long enough for a
         * normal transition and short enough that the correction is not visible as a flicker.
         */
        private const val TOGGLE_RECONCILE_DELAY_MS = 500L

        /**
         * Window used to collapse a burst of broadcasts into a single refresh.
         *
         * One ACL connect arrives as `ACL_CONNECTED` plus an A2DP and a headset
         * `CONNECTION_STATE_CHANGED`, and a disconnect as the same three again. Every refresh
         * that reaches `STATE_ON` opens fresh A2DP and Headset profile proxies over binder, so
         * without a coalescing window a single physical connection cost several proxy round
         * trips, each able to leave a 1.5 s query outstanding.
         */
        private const val REFRESH_COALESCE_MS = 150L

        /**
         * Max reconcile passes that enforce the latest tap's desired end-state. At the
         * 500ms reconcile delay this bounds enforcement to ~4s — long enough for an
         * adapter transition to settle, short enough not to fight later manual changes.
         */
        private const val MAX_RECONCILE_ATTEMPTS = 8
    }

    private val handler = Handler(Looper.getMainLooper())
    private var reconcileRunnable: Runnable? = null

    /**
     * Refresh entry point, debounced so a burst of broadcasts costs one profile-proxy round
     * trip instead of one per action.
     */
    private val pendingRefresh = Runnable { doRefreshTile() }

    /**
     * Monotonic refresh counter (main thread only). A resolve callback from an older
     * refresh is discarded once a newer refresh has started, so a slow profile query
     * (up to 1.5s) can never overwrite a fresher tile state with a stale one.
     */
    private var refreshGeneration = 0

    /**
     * End-state requested by the latest tap (true = Bluetooth on, false = off), or null
     * when the adapter has reached it. Enforced by reconcile passes: `enable()`/`disable()`
     * issued mid-transition (e.g. disable() while TURNING_ON on a rapid on→off tap pair)
     * can be ignored by the stack, losing the intent unless it is re-issued once settled.
     */
    private var desiredEnabled: Boolean? = null

    /** Reconcile passes spent enforcing [desiredEnabled]; capped by MAX_RECONCILE_ATTEMPTS. */
    private var reconcileAttempts = 0

    /** Battery-level receiver feeding [BluetoothBatteryCache] for the connected subtitle. */
    private var batteryReceiver: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        // Cache remote-device battery levels (best-effort, see BluetoothBatteryCache) and
        // repaint when one changes so the connected subtitle's percentage stays current.
        batteryReceiver = BluetoothBatteryCache.register(this) { refreshTile() }
    }

    override fun onTileAdded() {
        super.onTileAdded()
        if (BuildConfig.DEBUG) Log.d(TAG, "Tile added to Quick Settings panel")
        refreshTile()
    }

    /**
     * The tile refreshes itself in response to Bluetooth state through the manifest-declared
     * [BluetoothStateReceiver], which calls `requestListeningState` for every adapter and profile
     * change. Registering a second receiver here would receive those same broadcasts and refresh
     * again, so the two paths together doubled the proxy traffic on every connection event.
     */
    override fun onStartListening() {
        super.onStartListening()
        if (BuildConfig.DEBUG) Log.d(TAG, "Tile started listening")
        refreshTile()
    }

    override fun onStopListening() {
        super.onStopListening()
        if (BuildConfig.DEBUG) Log.d(TAG, "Tile stopped listening")
        // Deliberately do NOT cancel pending refresh/reconcile here: the shade often
        // collapses right after a tap, and cancelling would freeze the tile at whatever
        // it last showed (stale device name / Connecting…) and lose the tap's desired
        // end-state enforcement. Detached-tile safety is handled by the qsTile null
        // guard and the refresh-generation check in doRefreshTile.
    }

    override fun onTileRemoved() {
        cancelPendingWork()
        super.onTileRemoved()
    }

    override fun onDestroy() {
        // onStopListening is not guaranteed to run before the service is torn down, so anything
        // queued is cleaned up here as well.
        cancelPendingWork()
        batteryReceiver?.let { BluetoothBatteryCache.unregister(this, it) }
        batteryReceiver = null
        super.onDestroy()
    }

    /**
     * Single tap directly executes the Bluetooth action without opening the multi-step sheet.
     */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        if (BuildConfig.DEBUG) Log.d(TAG, "Tile tapped")

        val tile = qsTile ?: return

        // 1. Permission Check: On Android 12+, prompt user to grant permission if missing
        if (!BluetoothHelper.hasConnectPermission(this)) {
            openMainActivity()
            return
        }

        // readIsEnabled returns null when the adapter is missing or its state cannot be read.
        val wasEnabled = BluetoothHelper.readIsEnabled(this)

        if (wasEnabled == null) {
            openMainActivity()
            return
        }

        // 2. Perform direct single-tap toggle
        if (wasEnabled) {
            // Remember the requested end-state: reconcile enforces it once the adapter
            // settles, because disable() issued mid-transition (e.g. while TURNING_ON on a
            // rapid on→off tap pair) can be ignored by the stack.
            desiredEnabled = false
            reconcileAttempts = 0

            // Turning OFF: Immediate optimistic UI update
            applyTile(
                Tile.STATE_INACTIVE,
                getString(R.string.tile_state_off),
                R.drawable.ic_qs_bluetooth_off
            )

            val success = BluetoothHelper.disableBluetooth(this)
            if (BuildConfig.DEBUG) Log.d(TAG, "Direct disableBluetooth result: $success")

            // Always reconcile (not only on failure): verify the radio actually reached
            // OFF and enforce the desired end-state if the transition went elsewhere.
            scheduleReconcile()
        } else {
            desiredEnabled = true
            reconcileAttempts = 0

            // Turning ON: Immediate optimistic UI update
            applyTile(
                Tile.STATE_ACTIVE,
                getString(R.string.tile_state_connecting),
                R.drawable.ic_qs_bluetooth
            )

            val success = BluetoothHelper.enableBluetooth(this)
            if (BuildConfig.DEBUG) Log.d(TAG, "Direct enableBluetooth result: $success")

            if (!success) {
                // Fallback in case platform policy blocks enable()
                launchFromTile(BluetoothHelper.createEnableIntent(), requestCode = 1)
            }

            // Whether or not the request was accepted, re-read the adapter shortly so the tile
            // reflects what the radio actually did.
            scheduleReconcile()
        }
    }

    /** Opens the setup activity, collapsing the shade. Used when a tap cannot toggle. */
    private fun openMainActivity() {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        launchFromTile(mainIntent, requestCode = 0)
    }

    /**
     * Launches [intent] from the tile and collapses the shade, using the PendingIntent
     * overload required on API 34+ and the deprecated Intent overload below it.
     */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchFromTile(intent: Intent, requestCode: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    /**
     * Requests a tile refresh, coalescing any that are already queued.
     */
    private fun refreshTile() {
        handler.removeCallbacks(pendingRefresh)
        handler.postDelayed(pendingRefresh, REFRESH_COALESCE_MS)
    }

    /**
     * Queries Bluetooth state and updates Tile label, subtitle, state, and icon.
     */
    private fun doRefreshTile() {
        val tile = qsTile ?: return
        val generation = ++refreshGeneration

        BluetoothHelper.resolveTileInfo(this, getString(R.string.tile_label)) { info ->
            // A newer refresh superseded this one while its profile query was in flight:
            // applying it would resurrect stale state (e.g. Connecting… after toggle-off).
            if (generation != refreshGeneration) return@resolveTileInfo

            // Anti-flicker: while the latest tap's desired end-state is still pending,
            // lagging adapter reads transiently contradicting it (OFF right after an
            // enable tap, a device name right after a disable tap) must not repaint
            // over the optimistic state. Reconcile enforcement owns the end-state; once
            // it settles and clears the desire, the true state applies on the next refresh.
            if (BluetoothHelper.shouldSuppressCondition(info.condition, desiredEnabled)) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Suppressing transient ${info.condition} while desiredEnabled=$desiredEnabled")
                }
                return@resolveTileInfo
            }

            // resolveTileInfo always completes on the main thread, but a queued reconcile can
            // land after the tile stopped listening. Guard against updating a detached tile.
            if (qsTile == null) return@resolveTileInfo

            tile.label = info.label
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = info.subtitle
            }
            tile.state = info.state
            tile.icon = Icon.createWithResource(this, info.iconRes)
            tile.contentDescription = getString(
                R.string.tile_content_description,
                info.label,
                info.subtitle
            )
            tile.updateTile()
            if (BuildConfig.DEBUG) Log.d(TAG, "Tile updated: label='${info.label}', subtitle='${info.subtitle}', state=${info.state}")
        }
    }

    private fun applyTile(state: Int, subtitle: String, iconRes: Int) {
        val tile = qsTile ?: return
        tile.state = state
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.icon = Icon.createWithResource(this, iconRes)
        tile.contentDescription = getString(
            R.string.tile_content_description,
            getString(R.string.tile_label),
            subtitle
        )
        tile.updateTile()
    }

    /**
     * Re-reads the adapter shortly after a toggle, so a refused request cannot leave the tile
     * showing an optimistic value that never became true.
     */
    private fun scheduleReconcile() {
        cancelPendingReconcile()
        val runnable = Runnable {
            reconcileRunnable = null
            enforceDesiredState()
            refreshTile()
        }
        reconcileRunnable = runnable
        handler.postDelayed(runnable, TOGGLE_RECONCILE_DELAY_MS)
    }

    /**
     * Drives the adapter toward the latest tap's [desiredEnabled] end-state. Settled
     * mismatches re-issue `enable()`/`disable()` (a call made mid-transition may have
     * been ignored by the stack); transient states simply recheck on the next reconcile
     * pass, bounded by [MAX_RECONCILE_ATTEMPTS]. Reached end-states clear the desire.
     */
    private fun enforceDesiredState() {
        val desired = desiredEnabled ?: return
        if (reconcileAttempts >= MAX_RECONCILE_ATTEMPTS) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Reconcile: giving up enforcing desiredEnabled=$desired after $reconcileAttempts attempts")
            }
            clearDesiredState()
            return
        }
        reconcileAttempts++

        when (
            BluetoothHelper.desiredStateAction(
                BluetoothHelper.readAdapterState(this),
                desired
            )
        ) {
            BluetoothHelper.DesiredStateAction.NONE -> clearDesiredState()

            BluetoothHelper.DesiredStateAction.TURN_OFF -> {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Reconcile: adapter ON but desired OFF — re-issuing disableBluetooth")
                }
                BluetoothHelper.disableBluetooth(this)
                scheduleReconcile()
            }

            BluetoothHelper.DesiredStateAction.TURN_ON -> {
                val ok = BluetoothHelper.enableBluetooth(this)
                if (BuildConfig.DEBUG) Log.d(TAG, "Reconcile: re-issued enableBluetooth -> $ok")
                // A refused enable at settled OFF (platform policy) will not succeed on
                // retry; the tap-time fallback prompt already handled that case.
                if (ok) scheduleReconcile() else clearDesiredState()
            }

            BluetoothHelper.DesiredStateAction.RECHECK -> scheduleReconcile()
        }
    }

    private fun clearDesiredState() {
        desiredEnabled = null
        reconcileAttempts = 0
    }

    private fun cancelPendingReconcile() {
        reconcileRunnable?.let { handler.removeCallbacks(it) }
        reconcileRunnable = null
    }

    /** Full teardown: tile removed or service destroyed. Stop-listening keeps work queued. */
    private fun cancelPendingWork() {
        cancelPendingReconcile()
        handler.removeCallbacks(pendingRefresh)
        clearDesiredState()
    }
}
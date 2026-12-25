package auk.dialer.vroot.controller

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.telecom.CallAudioState
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.audioState

/**
 * Moves a call from the speaker to the earpiece when the phone is brought to the ear, and back
 * to the speaker when it is moved away. It only ever acts between those two routes, and only
 * returns to the speaker after its own switch, so a route the user picked is never overridden.
 * The sensor runs only between [start] and [stop].
 */
@Suppress("DEPRECATION")
class ProximityRouteSwitcher(
    context: Context,
    private val audioState: () -> CallAudioState?,
    private val setRoute: (Int) -> Unit
) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val handler = Handler(Looper.getMainLooper())
    private var listening = false
    private var switchedToEarpiece = false
    private var maxRange = 0f
    private var pendingNear = false
    private val applyPending = Runnable { apply(pendingNear) }

    fun start() {
        if (listening) return
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY, true)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (sensor == null) {
            Journal.note { "speaker at the ear: this phone has no proximity sensor" }
            return
        }
        maxRange = sensor.maximumRange
        listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        Journal.note { "speaker at the ear: ${if (listening) "listens" else "REFUSED to listen"} to ${sensor.name}, up to $maxRange, wakes the phone ${sensor.isWakeUpSensor}" }
    }

    fun stop() {
        if (!listening) return
        sensorManager.unregisterListener(this)
        handler.removeCallbacks(applyPending)
        listening = false
        Journal.note { "speaker at the ear: no longer listens" }
        switchedToEarpiece = false
    }

    /** The user chose a route: whatever this class did earlier no longer applies. */
    fun onUserRouteChange() {
        switchedToEarpiece = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val near = event.values[0] < maxRange
        Journal.note { "speaker at the ear: sensor at ${event.values[0]}, ${if (near) "near" else "far"}" }
        pendingNear = near
        handler.removeCallbacks(applyPending)
        handler.postDelayed(applyPending, STABLE_MS)
    }

    private fun apply(near: Boolean) {
        val state = audioState()
        if (state == null) {
            Journal.note { "speaker at the ear: Telecom has not told where the call is heard" }
            return
        }
        if (near) {
            // A watch or earbuds connected but not in use change nothing: the call is on the speaker.
            if (state.route == CallAudioState.ROUTE_SPEAKER && state.supportedRouteMask and CallAudioState.ROUTE_EARPIECE != 0) {
                Journal.note { "speaker at the ear: moves to the earpiece" }
                switchedToEarpiece = true
                setRoute(CallAudioState.ROUTE_EARPIECE)
            } else {
                Journal.note { "speaker at the ear: near, left as it is, audio ${audioState(state)}" }
            }
        } else if (switchedToEarpiece) {
            switchedToEarpiece = false
            if (state.route == CallAudioState.ROUTE_EARPIECE) {
                Journal.note { "speaker at the ear: moves back to the speaker" }
                setRoute(CallAudioState.ROUTE_SPEAKER)
            } else {
                Journal.note { "speaker at the ear: not moved back, the call left the earpiece meanwhile" }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val STABLE_MS = 300L
    }
}

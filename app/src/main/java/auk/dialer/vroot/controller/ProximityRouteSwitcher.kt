package auk.dialer.vroot.controller

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.telecom.CallAudioState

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
    private val setRoute: (Int) -> Unit,
    private val log: (String) -> Unit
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
            ?: return
        maxRange = sensor.maximumRange
        listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        if (!listening) return
        sensorManager.unregisterListener(this)
        handler.removeCallbacks(applyPending)
        listening = false
        switchedToEarpiece = false
    }

    /** The user chose a route: whatever this class did earlier no longer applies. */
    fun onUserRouteChange() {
        switchedToEarpiece = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val near = event.values[0] < maxRange
        log("proximity ${if (near) "near" else "far"}")
        pendingNear = near
        handler.removeCallbacks(applyPending)
        handler.postDelayed(applyPending, STABLE_MS)
    }

    private fun apply(near: Boolean) {
        val state = audioState() ?: return
        val supported = state.supportedRouteMask
        if (near) {
            val external = CallAudioState.ROUTE_WIRED_HEADSET or CallAudioState.ROUTE_BLUETOOTH
            if (state.route == CallAudioState.ROUTE_SPEAKER && supported and external == 0 &&
                supported and CallAudioState.ROUTE_EARPIECE != 0
            ) {
                log("proximity switch: speaker -> earpiece")
                switchedToEarpiece = true
                setRoute(CallAudioState.ROUTE_EARPIECE)
            }
        } else if (switchedToEarpiece) {
            switchedToEarpiece = false
            if (state.route == CallAudioState.ROUTE_EARPIECE) {
                log("proximity switch: earpiece -> speaker")
                setRoute(CallAudioState.ROUTE_SPEAKER)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val STABLE_MS = 300L
    }
}

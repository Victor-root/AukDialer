package auk.dialer.vroot.controller

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.CallAudioState
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.MotionWatch
import auk.dialer.vroot.controller.journal.audioState
import auk.dialer.vroot.controller.util.PhonePosture

/**
 * Moves a call from the speaker to the earpiece when the phone is brought to the ear, and back
 * to the speaker when it is moved away. It only ever acts between those two routes, and only
 * returns to the speaker after its own switch, so a route the user picked is never overridden.
 * A call can also start as if it had just been switched: on the speaker as soon as the phone is
 * away from the ear, without the user turning the speaker on first.
 * The proximity sensor alone is not believed: on many phones it is no real one, and says near on a
 * table or in the hand. The speaker is only left for the ear once the phone was raised to it too.
 * The sensors run only between [start] and [stop].
 */
@Suppress("DEPRECATION")
class ProximityRouteSwitcher(
    private val context: Context,
    private val audioState: () -> CallAudioState?,
    private val setRoute: (Int) -> Unit
) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val handler = Handler(Looper.getMainLooper())
    private val awake by lazy {
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AukDialer:ear_gesture")
            .apply { setReferenceCounted(false) }
    }
    private var listening = false
    private var switchedToEarpiece = false
    private var speakerFirstDone = false
    private var maxRange = 0f
    private var near: Boolean? = null
    private val gesture = EarGesture()
    private var tellsPosture = false
    private var raised = false
    private val applyPending = Runnable { near?.let(::apply) }

    fun start(speakerFirst: Boolean) {
        if (listening) return
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY, true)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (sensor == null) {
            Journal.note { "speaker at the ear: this phone has no proximity sensor" }
            return
        }
        // Once, or a call taken off hold would leave the earpiece the user went back to.
        if (speakerFirst && !speakerFirstDone) switchedToEarpiece = true
        speakerFirstDone = true
        maxRange = sensor.maximumRange
        listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        Journal.note { "speaker at the ear: ${if (listening) "listens" else "REFUSED to listen"} to ${sensor.name}, up to $maxRange, wakes the phone ${sensor.isWakeUpSensor}" }
        if (!listening) return
        tellsPosture = (sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))
            ?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) } ?: false
        MotionWatch.start(context)
    }

    fun stop() {
        if (!listening) return
        sensorManager.unregisterListener(this)
        MotionWatch.stop(context)
        handler.removeCallbacks(applyPending)
        awake.release()
        listening = false
        near = null
        gesture.reset()
        raised = false
        Journal.note { "speaker at the ear: no longer listens" }
        switchedToEarpiece = false
    }

    /** No call is left: the next one starts afresh. */
    fun onCallsEnded() {
        speakerFirstDone = false
    }

    /** Telecom told where the call is heard, which it may only do after the sensor has spoken. */
    fun onAudioStateChange() {
        if (switchedToEarpiece && near == false) applyOnceStable()
    }

    /** The user chose a route: whatever this class did earlier no longer applies. */
    fun onUserRouteChange() {
        switchedToEarpiece = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_PROXIMITY) {
            onPosture(PhonePosture(event.values))
            return
        }
        val near = event.values[0] < maxRange
        Journal.note { "speaker at the ear: sensor at ${event.values[0]}, ${if (near) "near" else "far"}, ${MotionWatch.lately()}" }
        this.near = near
        applyOnceStable()
    }

    private fun onPosture(posture: PhonePosture) {
        gesture.onPosture(SystemClock.elapsedRealtime(), posture)
        val wasRaised = raised
        raised = gesture.isRaised
        // The sensor may say near before the phone is all the way up.
        if (raised && !wasRaised && near == true) applyOnceStable()
    }

    /** With the screen off, the phone would sleep again before the decision, or before the end of the gesture. */
    private fun applyOnceStable() {
        awake.acquire(EarGesture.GESTURE_MS)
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
                if (tellsPosture && !gesture.isRaised) {
                    Journal.note { "speaker at the ear: near, but the phone was not raised to the ear, stays on the speaker" }
                    return
                }
                gesture.onAtEar()
                Journal.note { "speaker at the ear: moves to the earpiece" }
                switchedToEarpiece = true
                setRoute(CallAudioState.ROUTE_EARPIECE)
            } else {
                if (state.route == CallAudioState.ROUTE_EARPIECE) gesture.onAtEar()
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

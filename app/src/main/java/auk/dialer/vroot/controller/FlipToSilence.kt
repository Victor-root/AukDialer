package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.journal.Journal
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs

/**
 * Calls [onFlip] when the phone is turned screen down while it listens. Only a turn counts: a phone
 * already face down when listening starts must first be seen face up, or one lying on a table
 * would never ring. The sensor runs only between [start] and [stop].
 */
class FlipToSilence(context: Context, private val onFlip: () -> Unit) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var listening = false
    private var sawFaceUp = false
    private var faceDownSince = 0L

    fun start() {
        if (listening) return
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sawFaceUp = false
        faceDownSince = 0L
        listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        Journal.note { "turn over to silence: ${if (listening) "watches" else "REFUSED to watch"} the phone's position" }
    }

    fun stop() {
        if (!listening) return
        sensorManager.unregisterListener(this)
        listening = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val faceDown = event.values[2] < FACE_DOWN_Z &&
            abs(event.values[0]) < MAX_TILT && abs(event.values[1]) < MAX_TILT
        if (!faceDown) {
            // A tilted or upright phone is not "down" yet, but it does count as lifted off the table.
            if (!sawFaceUp) Journal.note { "turn over to silence: seen face up" }
            sawFaceUp = true
            faceDownSince = 0L
            return
        }
        if (!sawFaceUp) return
        if (faceDownSince == 0L) faceDownSince = event.timestamp
        if (event.timestamp - faceDownSince >= HOLD_NS) {
            stop()
            onFlip()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val FACE_DOWN_Z = -8f
        const val MAX_TILT = 3f
        const val HOLD_NS = 500_000_000L
    }
}

package auk.dialer.vroot.controller.journal

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.util.PhonePosture
import kotlin.math.abs
import kotlin.math.roundToInt

/** Whether the phone is held or lies still, to tell what its ear sensor says apart from what happens to it. */
internal object MotionWatch : SensorEventListener {
    // In m/s²: above the noise of a phone lying on a table.
    private const val MOVED = 0.6f
    private const val FLAT = 8.5f
    private const val PIVOT_MS = 1_000L
    private const val NOTED_TURN = 15

    private var last: FloatArray? = null
    private var startedAt = 0L
    private var movedAt = 0L
    private var seenAt = 0L

    /** Which way the ground pulls, over the last [PIVOT_MS]: the shaking of a hand is not in it where the phone can tell. */
    private val held = ArrayDeque<Pair<Long, PhonePosture>>()
    private var noted: PhonePosture? = null
    private var fromGravity = false

    fun start(context: Context) {
        if (!BuildConfig.DEBUG_TOOLS) return
        val sensors = context.getSystemService(SensorManager::class.java)
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        forget()
        movedAt = 0L
        startedAt = SystemClock.elapsedRealtime()
        sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { gravity ->
            fromGravity = true
            sensors.registerListener(this, gravity, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop(context: Context) {
        if (!BuildConfig.DEBUG_TOOLS) return
        context.getSystemService(SensorManager::class.java).unregisterListener(this)
        forget()
    }

    private fun forget() {
        last = null
        noted = null
        held.clear()
        fromGravity = false
    }

    fun lately(): String {
        val position = last ?: return "movement not known"
        val now = SystemClock.elapsedRealtime()
        val side = when {
            position[2] > FLAT -> "screen up"
            position[2] < -FLAT -> "screen down"
            else -> "tilted or upright"
        }
        val moved = if (movedAt == 0L) "still for ${seconds(now - startedAt)} or more" else "last moved ${seconds(now - movedAt)} ago"
        val stale = if (now - seenAt > 1_000L) ", last known ${seconds(now - seenAt)} ago" else ""
        return "phone $side, $moved$stale${posture()?.let { ", $it" }.orEmpty()}"
    }

    private fun posture(): String? {
        val now = held.lastOrNull()?.second ?: return null
        val turned = held.maxOf { it.second.angleTo(now) }
        return "screen ${now.fromFlat.roundToInt()}° from flat, leaning ${now.leaning.roundToInt()}°, turned ${turned.roundToInt()}° in the last second"
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_GRAVITY || !fromGravity) onHeld(PhonePosture(event.values))
        if (event.sensor.type == Sensor.TYPE_GRAVITY) return
        val before = last
        seenAt = SystemClock.elapsedRealtime()
        if (before != null && before.indices.any { abs(before[it] - event.values[it]) > MOVED }) movedAt = seenAt
        last = event.values.copyOf(3)
    }

    private fun onHeld(position: PhonePosture) {
        val now = SystemClock.elapsedRealtime()
        held.addLast(now to position)
        while (now - held.first().first > PIVOT_MS) held.removeFirst()
        if (noted?.let { it.angleTo(position) < NOTED_TURN } == true) return
        noted = position
        Journal.note { "phone held: ${posture()}" }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

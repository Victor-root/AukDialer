package auk.dialer.vroot.controller.journal

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import auk.dialer.vroot.BuildConfig
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
    private val held = ArrayDeque<Pair<Long, FloatArray>>()
    private var noted: FloatArray? = null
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

    /** How the phone is held: 0° from flat with its screen up, 90° upright or on its edge; leaning 0° with its top up. */
    private fun posture(): String? {
        val now = held.lastOrNull()?.second ?: return null
        val fromFlat = Math.toDegrees(acos((now[2] / length(now)).coerceIn(-1f, 1f)).toDouble()).roundToInt()
        val leaning = Math.toDegrees(atan2(now[0], now[1]).toDouble()).roundToInt()
        return "screen $fromFlat° from flat, leaning $leaning°, turned ${held.maxOf { angle(it.second, now) }}° in the last second"
    }

    private fun length(v: FloatArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).coerceAtLeast(0.01f)

    private fun angle(a: FloatArray, b: FloatArray): Int {
        val cosine = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (length(a) * length(b))
        return Math.toDegrees(acos(cosine.coerceIn(-1f, 1f)).toDouble()).roundToInt()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_GRAVITY || !fromGravity) onHeld(event.values.copyOf(3))
        if (event.sensor.type == Sensor.TYPE_GRAVITY) return
        val before = last
        seenAt = SystemClock.elapsedRealtime()
        if (before != null && before.indices.any { abs(before[it] - event.values[it]) > MOVED }) movedAt = seenAt
        last = event.values.copyOf(3)
    }

    private fun onHeld(position: FloatArray) {
        val now = SystemClock.elapsedRealtime()
        held.addLast(now to position)
        while (now - held.first().first > PIVOT_MS) held.removeFirst()
        if (noted?.let { angle(it, position) < NOTED_TURN } == true) return
        noted = position
        Journal.note { "phone held: ${posture()}" }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

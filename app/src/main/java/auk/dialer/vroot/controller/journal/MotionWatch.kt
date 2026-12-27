package auk.dialer.vroot.controller.journal

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import auk.dialer.vroot.BuildConfig
import kotlin.math.abs

/** Whether the phone is held or lies still, to tell what its ear sensor says apart from what happens to it. */
internal object MotionWatch : SensorEventListener {
    // In m/s²: above the noise of a phone lying on a table.
    private const val MOVED = 0.6f
    private const val FLAT = 8.5f

    private var last: FloatArray? = null
    private var startedAt = 0L
    private var movedAt = 0L
    private var seenAt = 0L

    fun start(context: Context) {
        if (!BuildConfig.DEBUG_TOOLS) return
        val sensors = context.getSystemService(SensorManager::class.java)
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        last = null
        movedAt = 0L
        startedAt = SystemClock.elapsedRealtime()
        sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop(context: Context) {
        if (!BuildConfig.DEBUG_TOOLS) return
        context.getSystemService(SensorManager::class.java).unregisterListener(this)
        last = null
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
        return "phone $side, $moved$stale"
    }

    override fun onSensorChanged(event: SensorEvent) {
        val before = last
        seenAt = SystemClock.elapsedRealtime()
        if (before != null && before.indices.any { abs(before[it] - event.values[it]) > MOVED }) movedAt = seenAt
        last = event.values.copyOf(3)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

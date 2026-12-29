package auk.dialer.vroot.testing

import android.hardware.Sensor
import android.hardware.SensorManager
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSensorManager

val sensors: ShadowSensorManager get() = shadowOf(app.getSystemService(SensorManager::class.java))

/** Puts a sensor of this [type] in the phone. */
fun addSensor(type: Int): Sensor = ShadowSensor.newInstance(type).also {
    shadowOf(it).setMaximumRange(5f)
    sensors.addSensor(it)
}

fun Sensor.reads(vararg values: Float, atMs: Long = 0) =
    sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder(this, values).setTimestamp(atMs * 1_000_000).build(), this)

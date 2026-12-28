package auk.dialer.vroot.controller.journal

import android.hardware.Sensor
import android.os.SystemClock
import auk.dialer.vroot.testing.addSensor
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.reads
import auk.dialer.vroot.testing.sensors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MotionWatchTest {
    private lateinit var position: Sensor
    private val unknown = "movement not known"

    @Before
    fun setUp() {
        position = addSensor(Sensor.TYPE_ACCELEROMETER)
        MotionWatch.start(app)
    }

    @Test
    fun itTellsHowThePhoneLies() {
        assertEquals(unknown, MotionWatch.lately())
        SystemClock.sleep(2500)
        position.reads(0f, 0f, 9.8f)
        assertEquals("phone screen up, still for 2.50 s or more", MotionWatch.lately())
        position.reads(0.3f, 0.2f, 9.5f)
        assertEquals("the trembling of a table", "phone screen up, still for 2.50 s or more", MotionWatch.lately())
        position.reads(0f, 9.5f, 2f)
        SystemClock.sleep(500)
        assertEquals("phone tilted or upright, last moved 0.50 s ago", MotionWatch.lately())
        position.reads(0f, 0f, -9.8f)
        assertEquals("phone screen down, last moved 0.00 s ago", MotionWatch.lately())
        SystemClock.sleep(3000)
        assertEquals("phone screen down, last moved 3.00 s ago, last known 3.00 s ago", MotionWatch.lately())
    }

    @Test
    fun itEndsWithTheCall() {
        position.reads(0f, 0f, 9.8f)
        MotionWatch.stop(app)
        assertTrue(sensors.listeners.isEmpty())
        assertEquals(unknown, MotionWatch.lately())
        MotionWatch.start(app)
        assertEquals("nothing left of the call before", unknown, MotionWatch.lately())
        MotionWatch.stop(app)
    }
}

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

    private fun lately() = MotionWatch.lately().substringBefore(", screen ")

    @Test
    fun itTellsHowThePhoneLies() {
        assertEquals(unknown, lately())
        SystemClock.sleep(2500)
        position.reads(0f, 0f, 9.8f)
        assertEquals("phone screen up, still for 2.50 s or more", lately())
        position.reads(0.3f, 0.2f, 9.5f)
        assertEquals("the trembling of a table", "phone screen up, still for 2.50 s or more", lately())
        position.reads(0f, 9.5f, 2f)
        SystemClock.sleep(500)
        assertEquals("phone tilted or upright, last moved 0.50 s ago", lately())
        position.reads(0f, 0f, -9.8f)
        assertEquals("phone screen down, last moved 0.00 s ago", lately())
        SystemClock.sleep(3000)
        assertEquals("phone screen down, last moved 3.00 s ago, last known 3.00 s ago", lately())
    }

    @Test
    fun itTellsAPhoneBroughtToTheEarFromOneHeldInFront() {
        fun posture() = MotionWatch.lately().substringAfter(", screen ")
        position.reads(0f, 6.93f, 6.93f)
        SystemClock.sleep(200)
        position.reads(0.5f, 6.8f, 7f)
        assertEquals("in front, a little unsteady", "44° from flat, leaning 4°, turned 3° in the last second", posture())
        SystemClock.sleep(300)
        position.reads(-6.93f, 6.93f, 0f)
        assertEquals("90° from flat, leaning -45°, turned 63° in the last second", posture())
        SystemClock.sleep(1500)
        position.reads(-6.93f, 6.93f, 0f)
        assertEquals("kept there", "90° from flat, leaning -45°, turned 0° in the last second", posture())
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

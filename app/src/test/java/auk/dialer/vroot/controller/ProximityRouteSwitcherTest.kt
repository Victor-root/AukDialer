package auk.dialer.vroot.controller

import android.hardware.Sensor
import android.os.Looper
import android.telecom.CallAudioState
import android.telecom.CallAudioState.ROUTE_BLUETOOTH
import android.telecom.CallAudioState.ROUTE_EARPIECE
import android.telecom.CallAudioState.ROUTE_SPEAKER
import auk.dialer.vroot.testing.addSensor
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.reads
import auk.dialer.vroot.testing.sensors
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Suppress("DEPRECATION")
class ProximityRouteSwitcherTest {
    private var route: Int? = ROUTE_EARPIECE
    private var supported = ROUTE_EARPIECE or ROUTE_SPEAKER or ROUTE_BLUETOOTH
    private val asked = mutableListOf<Int>()
    private val switcher = ProximityRouteSwitcher(
        app,
        audioState = { route?.let { CallAudioState(false, it, supported) } },
        setRoute = { asked += it; route = it }
    )
    private val distance by lazy { addSensor(Sensor.TYPE_PROXIMITY) }

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun bringToTheEar() { distance.reads(0f); pass(300) }
    private fun takeAway() { distance.reads(5f); pass(300) }
    /** What was asked for since the last time. */
    private fun asked() = asked.toList().also { asked.clear() }
    private fun start(speakerFirst: Boolean = false) { distance; switcher.start(speakerFirst) }

    @Test
    fun theSpeakerGoesToTheEarAndComesBack() {
        start()
        route = ROUTE_SPEAKER
        bringToTheEar()
        assertEquals(listOf(ROUTE_EARPIECE), asked())
        takeAway()
        assertEquals(listOf(ROUTE_SPEAKER), asked())
        bringToTheEar()
        assertEquals("as often as it moves", listOf(ROUTE_EARPIECE), asked())
    }

    @Test
    fun aCallHeardAtTheEarStaysThere() {
        start()
        bringToTheEar()
        takeAway()
        assertEquals(emptyList<Int>(), asked())
    }

    @Test
    fun aHeadsetIsLeftAlone() {
        start()
        route = ROUTE_BLUETOOTH
        bringToTheEar()
        takeAway()
        assertEquals(emptyList<Int>(), asked())
        route = ROUTE_SPEAKER
        bringToTheEar()
        route = ROUTE_BLUETOOTH
        asked()
        takeAway()
        assertEquals("the call left the ear meanwhile", emptyList<Int>(), asked())
        route = ROUTE_EARPIECE
        takeAway()
        assertEquals("and that is the end of it", emptyList<Int>(), asked())
    }

    @Test
    fun aDeviceWithoutAnEarpieceKeepsItsSpeaker() {
        supported = ROUTE_SPEAKER
        start()
        route = ROUTE_SPEAKER
        bringToTheEar()
        assertEquals(emptyList<Int>(), asked())
    }

    @Test
    fun whatTheUserChoosesStays() {
        start()
        route = ROUTE_SPEAKER
        bringToTheEar()
        switcher.onUserRouteChange()
        asked()
        takeAway()
        assertEquals(emptyList<Int>(), asked())
    }

    @Test
    fun aHandPassingByMovesNothing() {
        start()
        route = ROUTE_SPEAKER
        distance.reads(0f)
        pass(250)
        distance.reads(5f)
        pass(1000)
        assertEquals(emptyList<Int>(), asked())
        distance.reads(0f)
        pass(250)
        distance.reads(0f)
        pass(250)
        assertEquals("not steady for long enough", emptyList<Int>(), asked())
        pass(50)
        assertEquals(listOf(ROUTE_EARPIECE), asked())
    }

    @Test
    fun aCallMayStartOnTheSpeakerButOnlyOnce() {
        start(speakerFirst = true)
        takeAway()
        assertEquals(listOf(ROUTE_SPEAKER), asked())
        switcher.stop()
        route = ROUTE_EARPIECE
        start(speakerFirst = true)
        takeAway()
        assertEquals("back from hold, it stays at the ear", emptyList<Int>(), asked())
        switcher.stop()
        switcher.onCallsEnded()
        start(speakerFirst = true)
        takeAway()
        assertEquals("the next call", listOf(ROUTE_SPEAKER), asked())
    }

    @Test
    fun aCallThatStartsAtTheEarWaitsThereToBeMovedAway() {
        start(speakerFirst = true)
        bringToTheEar()
        assertEquals(emptyList<Int>(), asked())
        takeAway()
        assertEquals(listOf(ROUTE_SPEAKER), asked())
    }

    @Test
    fun thePhoneMayTellWhereTheCallIsHeardAfterTheSensorHasSpoken() {
        route = null
        start(speakerFirst = true)
        takeAway()
        assertEquals(emptyList<Int>(), asked())
        route = ROUTE_EARPIECE
        switcher.onAudioStateChange()
        pass(300)
        assertEquals(listOf(ROUTE_SPEAKER), asked())
        route = ROUTE_EARPIECE
        switcher.onAudioStateChange()
        pass(300)
        assertEquals("it has had its switch", emptyList<Int>(), asked())
    }

    @Test
    fun nothingIsHeardOfTheSensorOutsideACall() {
        switcher.start(false)
        assertTrue("without one there is nothing to hear", sensors.listeners.isEmpty())
        start()
        assertTrue(sensors.listeners.isNotEmpty())
        route = ROUTE_SPEAKER
        distance.reads(0f)
        switcher.stop()
        pass(1000)
        assertEquals("the call ended before", emptyList<Int>(), asked())
        assertTrue(sensors.listeners.isEmpty())
        switcher.stop()
    }
}

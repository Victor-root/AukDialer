package auk.dialer.vroot.controller

import android.hardware.Sensor
import android.os.Looper
import android.os.SystemClock
import android.telecom.CallAudioState
import android.telecom.CallAudioState.ROUTE_BLUETOOTH
import android.telecom.CallAudioState.ROUTE_EARPIECE
import android.telecom.CallAudioState.ROUTE_SPEAKER
import auk.dialer.vroot.testing.addSensor
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.reads
import auk.dialer.vroot.testing.sensors
import java.time.Duration
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager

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
    private val isKeptAwake get() = ShadowPowerManager.getLatestWakeLock()?.isHeld == true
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

    // On a phone that tells how it is held

    private val ground by lazy { addSensor(Sensor.TYPE_GRAVITY) }

    /** The phone held [fromFlat] degrees up from lying, and [leaning] to a side. */
    private fun held(fromFlat: Int, leaning: Int) {
        val up = Math.toRadians(fromFlat.toDouble())
        val side = Math.toRadians(leaning.toDouble())
        ground.reads((9.8 * sin(up) * sin(side)).toFloat(), (9.8 * sin(up) * cos(side)).toFloat(), (9.8 * cos(up)).toFloat())
        SystemClock.sleep(100)
    }
    private fun raise(side: Int = 1) = listOf(30 to 0, 50 to -20, 70 to -10, 85 to 10, 95 to 35, 95 to 45).forEach { (up, lean) -> held(up, lean * side) }
    private fun onTheSpeaker() {
        ground
        start()
        route = ROUTE_SPEAKER
    }

    @Test
    fun raisedToEitherEarThePhoneLeavesTheSpeakerForIt() {
        onTheSpeaker()
        for (side in listOf(1, -1)) {
            raise(side)
            bringToTheEar()
            assertEquals(listOf(ROUTE_EARPIECE), asked())
            held(60, 0)
            takeAway()
            held(30, 0)
            assertEquals(listOf(ROUTE_SPEAKER), asked())
        }
    }

    @Test
    fun aSensorThatIsWrongOnATableOrInTheHandMovesNothing() {
        onTheSpeaker()
        repeat(20) { held(0, 0) }
        bringToTheEar()
        assertEquals("on a table", emptyList<Int>(), asked())
        takeAway()
        listOf(24 to 10, 12 to 43, 41 to 23, 10 to -135, 46 to -69, 57 to -24, 30 to 0).forEach { (up, lean) ->
            held(up, lean)
            bringToTheEar()
            assertEquals("in the hand, at $up and $lean", emptyList<Int>(), asked())
        }
        takeAway()
        repeat(40) { held(75, 0) }
        bringToTheEar()
        assertEquals("held upright, without having moved", emptyList<Int>(), asked())
    }

    @Test
    fun theSensorMaySayNearBeforeThePhoneIsUp() {
        onTheSpeaker()
        held(30, 0)
        bringToTheEar()
        assertEquals(emptyList<Int>(), asked())
        raise()
        pass(300)
        assertEquals(listOf(ROUTE_EARPIECE), asked())
    }

    @Test
    fun aPhoneKeptAtTheEarGoesBackThereAfterASensorLost() {
        onTheSpeaker()
        raise()
        bringToTheEar()
        repeat(60) { held(95, 45) }
        takeAway()
        asked()
        bringToTheEar()
        assertEquals(listOf(ROUTE_EARPIECE), asked())
    }

    @Test
    fun thePhoneIsKeptAwakeUntilTheCallHasMoved() {
        start()
        assertFalse(isKeptAwake)
        route = ROUTE_SPEAKER
        listOf(0f, 5f).forEach {
            distance.reads(it)
            assertTrue(isKeptAwake)
            pass(299)
            assertTrue(isKeptAwake)
            assertEquals(emptyList<Int>(), asked())
            pass(1)
            assertEquals(1, asked().size)
            pass(3000)
            assertFalse("and no longer", isKeptAwake)
        }
        distance.reads(0f)
        switcher.stop()
        assertFalse("nor after the call", isKeptAwake)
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

package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.fakecall.VolumeButton.Down
import auk.dialer.vroot.controller.fakecall.VolumeButton.Up
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeGestureDetectorTest {
    private var now = 0L
    private var due: Pair<Long, () -> Unit>? = null
    private var asked = 0
    private val replayed = mutableListOf<VolumeButton>()

    private val timer = object : VolumeGestureDetector.Timer {
        override fun start(delayMs: Long, action: () -> Unit) { due = now + delayMs to action }
        override fun cancel() { due = null }
    }

    private fun detector(gesture: VolumeGesture) =
        VolumeGestureDetector(gesture, timer, { replayed += it }, { asked++ })

    private fun elapse(ms: Long) {
        now += ms
        due?.takeIf { it.first <= now }?.let { due = null; it.second() }
    }

    private fun VolumeGestureDetector.press(button: VolumeButton, heldMs: Long = 80, thenMs: Long = 120) {
        onButton(button, true); elapse(heldMs); onButton(button, false); elapse(thenMs)
    }

    @Test
    fun holdingAsksOnceAndGivesNothingBack() {
        val detector = detector(VolumeGesture.UpHeld)
        assertTrue(detector.onButton(Up, true))
        elapse(900)
        assertTrue(detector.onButton(Up, true))
        assertTrue(detector.onButton(Up, false))
        assertEquals(1, asked)
        assertEquals(emptyList<VolumeButton>(), replayed)
    }

    @Test
    fun aShortPressIsGivenBack() {
        val detector = detector(VolumeGesture.DownHeld)
        detector.press(Down)
        elapse(2000)
        assertEquals(0, asked)
        assertEquals(listOf(Down), replayed)
    }

    @Test
    fun holdingBothIsNotHoldingOne() {
        val detector = detector(VolumeGesture.UpHeld)
        detector.onButton(Up, true)
        assertFalse(detector.onButton(Down, true))
        elapse(3000)
        assertEquals(0, asked)
    }

    @Test
    fun theOtherButtonIsLeftAlone() {
        val detector = detector(VolumeGesture.UpHeld)
        assertFalse(detector.onButton(Down, true))
        assertFalse(detector.onButton(Down, false))
    }

    @Test
    fun onlyTheExactNumberOfPressesCounts() {
        for ((presses, expected) in listOf(1 to 0, 2 to 1, 3 to 0, 5 to 0)) {
            asked = 0
            val detector = detector(VolumeGesture.UpTwice)
            repeat(presses) { detector.press(Up) }
            elapse(1000)
            assertEquals("$presses presses", expected, asked)
        }
    }

    @Test
    fun aHeldOrMixedPressBreaksTheCount() {
        val detector = detector(VolumeGesture.UpTwice)
        detector.press(Up)
        detector.press(Up, heldMs = 600)
        elapse(1000)
        detector.press(Up)
        detector.press(Down)
        detector.press(Up)
        elapse(1000)
        assertEquals(0, asked)
        repeat(2) { detector.press(Up) }
        elapse(1000)
        assertEquals(1, asked)
    }

    @Test
    fun noGestureKeepsNothing() {
        assertFalse(detector(VolumeGesture.None).onButton(Up, true))
        assertFalse(detector(VolumeGesture.BothHeld).onButton(Up, true))
    }
}

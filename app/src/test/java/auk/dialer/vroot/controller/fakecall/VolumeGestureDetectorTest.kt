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
    private var playing = false
    private val replayed = mutableListOf<VolumeButton>()

    private val timer = object : VolumeGestureDetector.Timer {
        override fun start(delayMs: Long, action: () -> Unit) { due = now + delayMs to action }
        override fun cancel() { due = null }
    }

    private fun detector(gesture: VolumeGesture) =
        VolumeGestureDetector(gesture, timer, { playing }, { replayed += it }, { asked++ })

    private fun elapse(ms: Long) {
        val end = now + ms
        while (true) {
            val (at, action) = due?.takeIf { it.first <= end } ?: break
            due = null
            now = at
            action()
        }
        now = end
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
    fun upDownTwiceWantsThoseFourInThatOrder() {
        for ((presses, expected) in listOf(
            listOf(Up, Down, Up, Down) to 1,
            listOf(Up, Down) to 0,
            listOf(Down, Up, Down, Up) to 0,
            listOf(Up, Up, Down, Down) to 0,
            listOf(Up, Down, Up, Down, Up) to 0
        )) {
            asked = 0
            val detector = detector(VolumeGesture.UpDownTwice)
            presses.forEach { detector.press(it, thenMs = 450) }
            elapse(1000)
            assertEquals("$presses", expected, asked)
        }
    }

    @Test
    fun upDownTwiceMayOverlapButNotBeHeld() {
        val detector = detector(VolumeGesture.UpDownTwice)
        fun overlapping(lastHeldMs: Long) {
            repeat(2) { round ->
                detector.onButton(Up, true); elapse(60)
                detector.onButton(Down, true); elapse(40)
                detector.onButton(Up, false); elapse(if (round == 1) lastHeldMs else 60)
                detector.onButton(Down, false); elapse(100)
            }
            elapse(1000)
        }
        overlapping(lastHeldMs = 60)
        assertEquals(1, asked)
        overlapping(lastHeldMs = 600)
        assertEquals(1, asked)
        overlapping(lastHeldMs = 60)
        assertEquals(2, asked)
    }

    @Test
    fun pressesCountEvenWhenTheirReleaseIsNotTold() {
        fun askedBy(gesture: VolumeGesture, vararg buttons: VolumeButton): Int {
            asked = 0
            val detector = detector(gesture)
            for (button in buttons) {
                detector.onButton(button, true)
                elapse(300)
            }
            elapse(1000)
            return asked
        }
        assertEquals(1, askedBy(VolumeGesture.UpTwice, Up, Up))
        assertEquals(1, askedBy(VolumeGesture.DownThrice, Down, Down, Down))
        assertEquals(1, askedBy(VolumeGesture.UpDownTwice, Up, Down, Up, Down))
        assertEquals("one more", 0, askedBy(VolumeGesture.UpTwice, Up, Up, Up))
        assertEquals("one less", 0, askedBy(VolumeGesture.UpThrice, Up, Up))
        assertEquals("the other way round", 0, askedBy(VolumeGesture.UpDownTwice, Down, Up, Down, Up))
    }

    @Test
    fun aButtonHeldThatRepeatsIsNotPressedAgain() {
        val detector = detector(VolumeGesture.UpTwice)
        detector.onButton(Up, true)
        elapse(400)
        repeat(10) { detector.onButton(Up, true); elapse(50) }
        detector.onButton(Up, false)
        elapse(1000)
        assertEquals(0, asked)
    }

    @Test
    fun noGestureKeepsNothing() {
        assertFalse(detector(VolumeGesture.None).onButton(Up, true))
    }

    @Test
    fun bothHeldAsksOnceHoweverFarApart() {
        for (gap in listOf(20L, 300L)) {
            asked = 0
            val detector = detector(VolumeGesture.BothHeld)
            detector.onButton(Up, true)
            elapse(gap)
            detector.onButton(Down, true)
            elapse(3000)
            detector.onButton(Down, false)
            elapse(1000)
            detector.onButton(Up, false)
            assertEquals(1, asked)
        }
        assertEquals(emptyList<VolumeButton>(), replayed)
    }

    @Test
    fun bothPressedBrieflyDoesNothing() {
        val detector = detector(VolumeGesture.BothHeld)
        detector.onButton(Up, true)
        detector.onButton(Down, true)
        elapse(400)
        detector.onButton(Up, false)
        detector.onButton(Down, false)
        elapse(3000)
        assertEquals(0, asked)
        assertEquals(emptyList<VolumeButton>(), replayed)
    }

    @Test
    fun oneButtonStillChangesTheVolumeWhenBothAreWatched() {
        val detector = detector(VolumeGesture.BothHeld)
        detector.press(Down)
        assertEquals(listOf(Down), replayed)
        replayed.clear()
        detector.press(Up, heldMs = 600)
        elapse(1000)
        assertEquals(List(5) { Up }, replayed)
        assertEquals(0, asked)
    }

    @Test
    fun aSingleButtonOnlyChangesTheVolumeWhilePlaying() {
        playing = true
        val held = detector(VolumeGesture.UpHeld)
        assertFalse(held.onButton(Up, true))
        elapse(2000)
        assertFalse(held.onButton(Up, false))
        val twice = detector(VolumeGesture.UpTwice)
        repeat(2) { twice.press(Up) }
        elapse(1000)
        assertEquals(0, asked)
    }

    @Test
    fun aPressBegunBeforePlayingIsStillGivenBack() {
        val detector = detector(VolumeGesture.UpHeld)
        assertTrue(detector.onButton(Up, true))
        playing = true
        assertTrue(detector.onButton(Up, false))
        assertEquals(listOf(Up), replayed)
    }
}

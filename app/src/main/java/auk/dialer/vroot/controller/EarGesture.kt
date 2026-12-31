package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.util.PhonePosture

/**
 * Tells a phone brought to the ear from one held in front of the face or lying on a table. At the
 * ear its screen faces sideways, and it turned a good deal to get there. Measured on a call: about
 * 90 to 100° from flat at the ear, after as much of a turn, against 60° at the very most in the hand.
 */
class EarGesture {
    private val postures = ArrayDeque<Pair<Long, PhonePosture>>()
    private var atEar = false

    val isRaised: Boolean
        get() {
            val current = postures.lastOrNull()?.second ?: return false
            return current.fromFlat >= RAISED && (atEar || postures.any { it.second.angleTo(current) >= TURNED })
        }

    fun onPosture(now: Long, posture: PhonePosture) {
        postures.addLast(now to posture)
        while (now - postures.first().first > GESTURE_MS) postures.removeFirst()
        if (posture.fromFlat < LOWERED) atEar = false
    }

    /** The phone is at the ear: it takes no new gesture to be there until it is lowered. */
    fun onAtEar() {
        atEar = true
    }

    fun reset() {
        postures.clear()
        atEar = false
    }

    companion object {
        const val GESTURE_MS = 3_000L
        private const val RAISED = 65f
        private const val LOWERED = 50f
        private const val TURNED = 35f
    }
}

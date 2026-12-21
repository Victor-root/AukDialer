package auk.dialer.vroot.controller.fakecall

/**
 * What to do on the volume buttons to ask for the fake call. [BothHeld] is Android's own shortcut,
 * which the user points at the app in the accessibility settings; the others are watched by
 * [VolumeButtonsService]. [presses] is 0 for a button held. [value] is what the settings keep.
 */
enum class VolumeGesture(val value: Int, val button: VolumeButton? = null, val presses: Int = 0) {
    None(0),
    BothHeld(1),
    UpHeld(2, VolumeButton.Up),
    DownHeld(3, VolumeButton.Down),
    UpTwice(4, VolumeButton.Up, 2),
    DownTwice(5, VolumeButton.Down, 2),
    UpThrice(6, VolumeButton.Up, 3),
    DownThrice(7, VolumeButton.Down, 3);

    companion object {
        fun of(value: Int) = entries.firstOrNull { it.value == value } ?: None
    }
}

enum class VolumeButton { Up, Down }

/**
 * Finds [gesture] in the presses of the volume buttons. Repeated presses go on to change the volume as
 * usual, and count only when exactly as many as asked are followed by a pause: a volume turned up in
 * a hurry goes past them. A button that can be held is kept from Android until it is known whether it
 * is: a press let go before then is given back through [replay].
 */
class VolumeGestureDetector(
    private val gesture: VolumeGesture,
    private val timer: Timer,
    private val replay: (VolumeButton) -> Unit,
    private val onGesture: () -> Unit
) {
    /** Runs one thing after a time, in place of the one it was still to run. */
    interface Timer {
        fun start(delayMs: Long, action: () -> Unit)
        fun cancel()
    }

    private var holding = false
    private var held = false
    private var presses = 0

    /** Takes a button going down or up, and says whether to keep it from Android. */
    fun onButton(button: VolumeButton, down: Boolean): Boolean {
        if (gesture.button == null) return false
        return if (gesture.presses == 0) onHoldable(button, down) else onCounted(button, down)
    }

    fun reset() {
        timer.cancel()
        holding = false
        held = false
        presses = 0
    }

    private fun onHoldable(button: VolumeButton, down: Boolean): Boolean {
        if (button != gesture.button) {
            // Both together is another gesture, the phone's own.
            if (holding) timer.cancel()
            return false
        }
        if (down) {
            // A button held repeats its press on some phones.
            if (holding) return true
            holding = true
            held = false
            timer.start(HOLD_MS) {
                held = true
                onGesture()
            }
        } else if (holding) {
            timer.cancel()
            holding = false
            if (!held) replay(button)
        } else {
            return false
        }
        return true
    }

    private fun onCounted(button: VolumeButton, down: Boolean): Boolean {
        if (button != gesture.button) {
            reset()
        } else if (down) {
            // Held rather than pressed: the volume runs up or down, and this is no part of the count.
            if (!holding) {
                holding = true
                presses++
                timer.start(PRESS_MS) { presses = IGNORED }
            }
        } else {
            holding = false
            timer.start(PRESS_MS) {
                val asked = presses == gesture.presses
                presses = 0
                if (asked) onGesture()
            }
        }
        return false
    }

    companion object {
        const val HOLD_MS = 800L
        const val PRESS_MS = 350L
        private const val IGNORED = -1000
    }
}

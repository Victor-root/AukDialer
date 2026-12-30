package auk.dialer.vroot.controller.fakecall

/**
 * What to do on the volume buttons to ask for the fake call, watched by [VolumeButtonsService].
 * [BothHeld] can also be Android's own shortcut, once the user has pointed it at the app in the
 * accessibility settings. The others hold one button, or press them in the order given.
 * [value] is what the settings keep.
 */
enum class VolumeGesture(val value: Int, val held: VolumeButton? = null, val presses: List<VolumeButton> = emptyList()) {
    None(0),
    BothHeld(1),
    UpHeld(2, VolumeButton.Up),
    DownHeld(3, VolumeButton.Down),
    UpTwice(4, presses = List(2) { VolumeButton.Up }),
    DownTwice(5, presses = List(2) { VolumeButton.Down }),
    UpThrice(6, presses = List(3) { VolumeButton.Up }),
    DownThrice(7, presses = List(3) { VolumeButton.Down }),
    UpDownTwice(8, presses = listOf(VolumeButton.Up, VolumeButton.Down, VolumeButton.Up, VolumeButton.Down));

    companion object {
        fun of(value: Int) = entries.firstOrNull { it.value == value } ?: None
    }
}

enum class VolumeButton { Up, Down }

/**
 * Finds [gesture] in the presses of the volume buttons. Repeated presses go on to change the volume as
 * usual, and count only when exactly those asked are followed by a pause: a volume turned up in a
 * hurry goes past them. A button that can be held is kept from Android until it is known whether it
 * is: a press let go before then is given back through [replay]. While [mediaPlaying], the gestures on
 * a single button are left out: it is there to change the volume.
 */
class VolumeGestureDetector(
    private val gesture: VolumeGesture,
    private val timer: Timer,
    private val mediaPlaying: () -> Boolean,
    private val replay: (VolumeButton) -> Unit,
    private val onGesture: () -> Unit
) {
    /** Runs one thing after a time, in place of the one it was still to run. */
    interface Timer {
        fun start(delayMs: Long, action: () -> Unit)
        fun cancel()
    }

    /** A finger takes longer to go from one button to the other than to press the same one again. */
    private val pauseMs = if (gesture.presses.distinct().size > 1) ALTERNATE_MS else PRESS_MS

    private var holding = false
    private var held = false
    private val presses = mutableListOf<VolumeButton>()
    private var ignored = false
    private var releasesUntold = false
    private val pressed = mutableSetOf<VolumeButton>()

    /** Takes a button going down or up, and says whether to keep it from Android. */
    fun onButton(button: VolumeButton, down: Boolean): Boolean {
        if (gesture == VolumeGesture.BothHeld) return onBoth(button, down)
        if (gesture == VolumeGesture.None) return false
        if (down && !holding && pressed.isEmpty() && mediaPlaying()) {
            reset()
            return false
        }
        return if (gesture.held != null) onHoldable(button, down) else onPressed(button, down)
    }

    fun reset() {
        timer.cancel()
        holding = false
        held = false
        presses.clear()
        ignored = false
        releasesUntold = false
        pressed.clear()
    }

    /** However far apart the two go down, where Android's own shortcut wants them almost at once. */
    private fun onBoth(button: VolumeButton, down: Boolean): Boolean {
        if (down) {
            if (!pressed.add(button)) return true
            if (pressed.size == 1) {
                held = false
                timer.start(REPEAT_AFTER_MS) { repeatVolume(button) }
            } else {
                held = true
                timer.start(HOLD_MS, onGesture)
            }
        } else {
            if (!pressed.remove(button)) return false
            timer.cancel()
            if (pressed.isEmpty() && !held) replay(button)
        }
        return true
    }

    /** What Android does with a button held alone. */
    private fun repeatVolume(button: VolumeButton) {
        held = true
        replay(button)
        timer.start(REPEAT_MS) { repeatVolume(button) }
    }

    private fun onHoldable(button: VolumeButton, down: Boolean): Boolean {
        if (button != gesture.held) {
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

    private fun onPressed(button: VolumeButton, down: Boolean): Boolean {
        if (down) {
            if (!pressed.add(button)) {
                // A button held repeats its press on some phones.
                if (ignored) return false
                // Too soon to be one: it was let go. With the screen off, LineageOS does not tell.
                releasesUntold = true
                pressed.retainAll(setOf(button))
            }
            presses += button
            if (releasesUntold) {
                timer.start(pauseMs, ::conclude)
            } else {
                // Held rather than pressed: the volume runs up or down, and this is no part of the gesture.
                timer.start(PRESS_MS) { ignored = true }
            }
        } else if (pressed.remove(button) && pressed.isEmpty()) {
            timer.start(pauseMs, ::conclude)
        }
        return false
    }

    private fun conclude() {
        val asked = !ignored && presses == gesture.presses
        reset()
        if (asked) onGesture()
    }

    companion object {
        const val HOLD_MS = 800L
        const val PRESS_MS = 350L
        const val ALTERNATE_MS = 600L
        const val REPEAT_AFTER_MS = 400L
        const val REPEAT_MS = 50L
    }
}

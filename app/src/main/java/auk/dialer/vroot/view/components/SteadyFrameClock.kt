package auk.dialer.vroot.view.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

/**
 * Runs the activity's animations on a [SteadyFrameClock]. To call before setContent.
 */
fun ComponentActivity.runAnimationsOnSteadyClock() {
    val ui = AndroidUiDispatcher.CurrentThread
    val clock = SteadyFrameClock(checkNotNull(ui[MonotonicFrameClock]))
    val root = window.decorView
    root.compositionContext = root.createLifecycleAwareWindowRecomposer(ui + clock, lifecycle)
}

/**
 * The screen's frame clock, except that a late frame after frames on time, or after a pause, moves
 * the animations on by a single frame rather than by all the time it took.
 *
 * A screen change starts in the very frame that builds the screen coming in, which can take a slow
 * phone 60 to 110 ms: the slide then showed its first position already a third of the way in. Frames
 * often late, a phone that cannot keep up, keep the real time, so an animation never runs slower than
 * it should for long: held back every other frame, a slide went in uneven steps.
 */
private class SteadyFrameClock(private val base: MonotonicFrameClock) : MonotonicFrameClock {
    private var lastFrame = NoFrame
    private var lastShown = 0L
    private var onTimeStreak = 0
    // The display's frame interval: the middle one of the recent frames on time, which follows a change
    // of refresh rate and shrugs off the odd frame that comes early.
    private val recent = LongArray(RecentFrames) { DefaultInterval }
    private var recentIndex = 0

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
        base.withFrameNanos { frame -> onFrame(shown(frame)) }

    private fun shown(frame: Long): Long {
        if (frame == lastFrame) return lastShown
        if (lastFrame == NoFrame) {
            lastFrame = frame
            lastShown = frame
            return frame
        }
        val delta = frame - lastFrame
        val interval = recent.sortedArray()[RecentFrames / 2]
        // Longer than any frame takes to build: nothing asked for frames meanwhile, and nothing was late.
        val paused = delta > PauseNanos
        val late = !paused && delta > interval * 3 / 2
        if (paused) onTimeStreak = SteadyFrames
        val hold = late && onTimeStreak >= SteadyFrames
        onTimeStreak = if (late) 0 else onTimeStreak + 1
        if (!paused && !late) {
            recent[recentIndex] = delta
            recentIndex = (recentIndex + 1) % RecentFrames
        }
        lastFrame = frame
        lastShown += if (hold) interval else delta
        return lastShown
    }

    private companion object {
        const val NoFrame = Long.MIN_VALUE
        const val RecentFrames = 32
        const val SteadyFrames = 3
        const val PauseNanos = 250_000_000L
        const val DefaultInterval = 16_666_667L
    }
}

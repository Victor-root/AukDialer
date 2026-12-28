package auk.dialer.vroot.testing

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset

/** A finger on the screen, whose touches go through [window] as the phone's own do. */
class Finger(private val window: () -> View) {
    private var downAt = 0L

    fun down(at: Offset) = touch(MotionEvent.ACTION_DOWN, at)
    fun move(to: Offset) = touch(MotionEvent.ACTION_MOVE, to)
    fun up(at: Offset) = touch(MotionEvent.ACTION_UP, at)
    fun cancel(at: Offset) = touch(MotionEvent.ACTION_CANCEL, at)

    /** Down on another window, which this one is only told of. */
    fun outside(at: Offset) = touch(MotionEvent.ACTION_OUTSIDE, at)

    private fun touch(action: Int, at: Offset) {
        SystemClock.sleep(16)
        if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
        send(MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, at.x, at.y, 0))
    }

    fun tap(at: Offset, forMs: Long = 0) {
        down(at)
        SystemClock.sleep(forMs)
        up(at)
    }

    fun slide(from: Offset, to: Offset, steps: Int = 10) {
        down(from)
        for (step in 1..steps) move(from + (to - from) * (step / steps.toFloat()))
        up(to)
    }

    /** Two fingers set down and lifted together. */
    fun tapWithTwo(one: Offset, other: Offset) {
        val fingers = listOf(one, other).mapIndexed { id, at ->
            MotionEvent.PointerProperties().also { it.id = id } to MotionEvent.PointerCoords().also { it.x = at.x; it.y = at.y }
        }
        fun touch(action: Int, count: Int) = send(
            MotionEvent.obtain(
                downAt, SystemClock.uptimeMillis(), action, count, fingers.map { it.first }.toTypedArray(),
                fingers.map { it.second }.toTypedArray(), 0, 0, 1f, 1f, 0, 0, 0, 0
            )
        )
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        downAt = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, 1)
        touch(MotionEvent.ACTION_POINTER_DOWN or second, 2)
        touch(MotionEvent.ACTION_POINTER_UP or second, 2)
        touch(MotionEvent.ACTION_UP, 1)
    }

    private fun send(event: MotionEvent) {
        window().dispatchTouchEvent(event)
        event.recycle()
    }
}

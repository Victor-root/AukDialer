package auk.dialer.vroot.controller.util

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.journal.Journal

/** Debug builds only: what slows the screen down, logged under [TAG] for reading in Logcat. */
object PerfLog {
    const val TAG = "AukPerf"

    /** The screen in front, named in each late frame so its lines can be told apart. */
    @Volatile
    var screen: String = "?"

    fun d(message: String) {
        if (BuildConfig.DEBUG_TOOLS) Log.d(TAG, message)
    }

    /** Runs [block] and notes in the journal [what] it did, from its result, and how long it took. */
    inline fun <T> timed(what: (T) -> String, block: () -> T): T {
        if (!BuildConfig.DEBUG_TOOLS) return block()
        val startedAt = SystemClock.elapsedRealtime()
        val result = block()
        Journal.note { "${what(result)} in ${SystemClock.elapsedRealtime() - startedAt} ms" }
        return result
    }

    /** Logs every frame of [window] that missed its deadline, with where its time went. */
    fun watchFrames(window: Window) {
        if (!BuildConfig.DEBUG_TOOLS) return
        val handler = Handler(HandlerThread("AukPerfFrames").apply { start() }.looper)
        val stutters = Stutters(handler)
        @Suppress("DEPRECATION")
        val frameMs = 1000.0 / window.windowManager.defaultDisplay.refreshRate
        window.addOnFrameMetricsAvailableListener({ _, metrics, _ ->
            fun ms(id: Int) = metrics.getMetric(id) / 1_000_000.0
            val total = ms(FrameMetrics.TOTAL_DURATION)
            // The deadline the system gave the frame, which follows the screen's refresh rate.
            val deadline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ms(FrameMetrics.DEADLINE) else frameMs
            if (total > deadline + 1) {
                stutters.add(screen, total.toInt())
                d(
                    "late frame [%s] %.1f ms for %.1f: input %.1f, animation %.1f, layout %.1f, draw %.1f, sync %.1f, gpu %.1f, delay %.1f".format(
                        screen,
                        total,
                        deadline,
                        ms(FrameMetrics.INPUT_HANDLING_DURATION),
                        ms(FrameMetrics.ANIMATION_DURATION),
                        ms(FrameMetrics.LAYOUT_MEASURE_DURATION),
                        ms(FrameMetrics.DRAW_DURATION),
                        ms(FrameMetrics.SYNC_DURATION),
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ms(FrameMetrics.GPU_DURATION) else 0.0,
                        ms(FrameMetrics.UNKNOWN_DELAY_DURATION)
                    )
                )
            }
        }, handler)
    }

    /** Tells the journal of the late frames of a movement in one line, once it is over. */
    private class Stutters(private val handler: Handler) {
        private var frames = 0
        private var worst = 0
        private var on = ""

        fun add(screen: String, ms: Int) {
            if (frames > 0 && screen != on) tell()
            on = screen
            frames++
            worst = maxOf(worst, ms)
            handler.removeCallbacksAndMessages(this)
            handler.postDelayed(::tell, this, OVER_AFTER_MS)
        }

        private fun tell() {
            if (worst >= SEEN_MS) Journal.note { "smoothness: $frames late frames, the worst $worst ms, on $on" }
            frames = 0
            worst = 0
        }
    }

    private const val OVER_AFTER_MS = 1000L

    /** A frame this late is one the eye catches. */
    private const val SEEN_MS = 50
}

package auk.dialer.vroot.controller.util

import android.os.Looper
import android.os.SystemClock
import android.util.Printer
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.journal.Journal

/**
 * Debug builds only: names what the main thread was doing during any message it took more than
 * [SLOW_MS] to handle (a frame's measure, composition or draw, a posted task), logged under
 * [PerfLog.TAG]. A late frame says which phase was slow; this says which code.
 *
 * A message is sampled only once it has run for [SAMPLE_AFTER_MS], every [INTERVAL_MS], so a thread
 * that keeps up is left alone.
 */
object MainThreadSampler {
    private const val SLOW_MS = 12L
    private const val STUCK_MS = 150L
    private const val SAMPLE_AFTER_MS = 6L
    private const val INTERVAL_MS = 4L
    private const val TOP = 6

    private val lock = Any()
    private val samples = ArrayList<Array<StackTraceElement>>()
    private var startedAt = 0L
    private var dispatching = ""

    fun start() {
        if (!BuildConfig.DEBUG_TOOLS) return
        val mainLooper = Looper.getMainLooper()
        mainLooper.setMessageLogging(Printer { line ->
            if (line.startsWith(">>>>> Dispatching to ")) {
                synchronized(lock) {
                    samples.clear()
                    dispatching = line.removePrefix(">>>>> Dispatching to ")
                    startedAt = SystemClock.elapsedRealtime()
                }
            } else if (line.startsWith("<<<<< Finished to ")) {
                finish()
            }
        })
        Thread({
            while (true) {
                Thread.sleep(INTERVAL_MS)
                val started = synchronized(lock) { startedAt }
                if (started != 0L && SystemClock.elapsedRealtime() - started > SAMPLE_AFTER_MS) {
                    val stack = mainLooper.thread.stackTrace
                    synchronized(lock) { if (startedAt == started) samples += stack }
                }
            }
        }, "AukPerfSampler").apply { isDaemon = true }.start()
    }

    private fun finish() {
        val taken: List<Array<StackTraceElement>>
        val took: Long
        val what: String
        synchronized(lock) {
            took = SystemClock.elapsedRealtime() - startedAt
            what = dispatching
            taken = ArrayList(samples)
            samples.clear()
            startedAt = 0L
        }
        if (took < SLOW_MS) return
        if (took >= STUCK_MS) Journal.note { "smoothness: the app was stuck for $took ms, ${summary(taken).trim().replace("\n  ", ", ")}" }
        PerfLog.d("slow message $took ms, ${taken.size} samples: ${what.take(160)}\n${summary(taken)}")
    }

    private fun summary(taken: List<Array<StackTraceElement>>): String {
        if (taken.isEmpty()) return "  (no sample: it ended between two)"
        fun name(e: StackTraceElement) = "${e.className.substringAfterLast('.')}.${e.methodName}"
        val leaves = taken.groupingBy { name(it.first()) }.eachCount().entries.sortedByDescending { it.value }.take(TOP)
        // Each frame once per sample: what the thread was inside of, not only where it stood.
        val inside = HashMap<String, Int>()
        for (stack in taken) {
            stack.filter { it.className.startsWith("auk.dialer.vroot") }.map(::name).distinct().forEach { inside.merge(it, 1, Int::plus) }
        }
        val app = inside.entries.sortedByDescending { it.value }.take(TOP)
        return buildString {
            append("  at: ").append(leaves.joinToString("; ") { "${it.value}x ${it.key}" })
            if (app.isNotEmpty()) append("\n  in app code: ").append(app.joinToString("; ") { "${it.value}x ${it.key}" })
        }
    }
}

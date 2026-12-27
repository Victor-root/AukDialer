package auk.dialer.vroot.controller.util

import android.os.Looper
import android.os.SystemClock
import android.util.Printer
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.journal.Journal

private const val SAMPLE_AFTER_MS = 6L
// At 4 ms intervals this covers the threshold for reporting a stuck message.
private const val MAX_SAMPLES = 40
private const val MAX_DEPTH = 128

/**
 * Debug builds only: names what the main thread was doing during any message it took more than
 * [SLOW_MS] to handle (a frame's measure, composition or draw, a posted task), logged under
 * [PerfLog.TAG]. A late frame says which phase was slow; this says which code.
 *
 * A message is sampled only once it has run for [SAMPLE_AFTER_MS], every [INTERVAL_MS], so a thread
 * that keeps up is left alone. Stop sampling a long message after the first [MAX_SAMPLES] attempts.
 */
object MainThreadSampler {
    private const val SLOW_MS = 12L
    private const val STUCK_MS = 150L
    private const val INTERVAL_MS = 4L
    private const val TOP = 6

    private val samples = DispatchSamples()
    private var running = false
    private var dispatching = ""

    @Synchronized
    fun start() {
        if (!BuildConfig.DEBUG_TOOLS || running) return
        val mainLooper = Looper.getMainLooper()
        mainLooper.setMessageLogging(Printer { line ->
            if (line.startsWith(">>>>> Dispatching to ")) {
                dispatching = line.removePrefix(">>>>> Dispatching to ")
                samples.begin(SystemClock.elapsedRealtime())
            } else if (line.startsWith("<<<<< Finished to ")) {
                finish()
            }
        })
        Thread({
            val capture: () -> Array<StackTraceElement> = { mainLooper.thread.stackTrace }
            while (true) {
                Thread.sleep(INTERVAL_MS)
                samples.sample(SystemClock.elapsedRealtime(), capture)
            }
        }, "AukPerfSampler").apply { isDaemon = true }.start()
        running = true
    }

    private fun finish() {
        val took = SystemClock.elapsedRealtime() - samples.startedAt
        val taken = samples.finish()
        if (took < SLOW_MS) return
        if (took >= STUCK_MS) Journal.note { "smoothness: the app was stuck for $took ms, ${summary(taken).trim().replace("\n  ", ", ")}" }
        PerfLog.d("slow message $took ms, ${taken.size} samples: ${dispatching.take(160)}\n${summary(taken)}")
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

internal class DispatchSamples {
    private val stacks = ArrayList<Array<StackTraceElement>>()
    private var remaining = 0
    var startedAt = 0L
        private set

    @Synchronized
    fun begin(now: Long) {
        stacks.clear()
        startedAt = now
        remaining = MAX_SAMPLES
    }

    fun sample(now: Long, capture: () -> Array<StackTraceElement>) {
        val started = synchronized(this) {
            if (remaining == 0 || now - startedAt <= SAMPLE_AFTER_MS) return
            remaining--
            startedAt
        }
        // Never make the main thread wait for a stack walk. The message may end during it.
        val stack = capture()
        if (stack.isEmpty()) return
        val kept = if (stack.size <= MAX_DEPTH) stack else stack.copyOfRange(0, MAX_DEPTH)
        synchronized(this) {
            if (startedAt == started) stacks += kept
        }
    }

    @Synchronized
    fun finish(): List<Array<StackTraceElement>> {
        startedAt = 0L
        remaining = 0
        val taken = ArrayList(stacks)
        stacks.clear()
        return taken
    }
}

package auk.dialer.vroot.testing

import android.os.Looper
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import org.robolectric.Shadows.shadowOf

private const val FRAME_MS = 16L

// Only there to end a run stuck for good: nothing is meant to come near it, however slow the machine.
private const val STUCK_NS = 60_000_000_000

/**
 * Lets [ms] go by on the phone. What the app reads and writes away from its screen takes none of it: the clock
 * waits for it, or a test would not see the same on a slow machine.
 */
fun letPass(ms: Long) {
    endBackgroundWork()
    for (passed in 0 until ms step FRAME_MS) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(minOf(FRAME_MS, ms - passed)))
        endBackgroundWork()
    }
}

private fun endBackgroundWork() {
    val main = shadowOf(Looper.getMainLooper())
    val deadline = System.nanoTime() + STUCK_NS
    do {
        main.idle()
        val works = worksInTheBackground()
        if (works) {
            check(System.nanoTime() < deadline) { "still working in the background: $pool\n${workers()}" }
            Thread.sleep(1)
        }
    } while (works || !main.isIdle)
}

// Dispatchers.IO runs on it too.
private val pool = (Dispatchers.Default as ExecutorCoroutineDispatcher).executor
private val WORK = Regex("""running workers queues = \[(.*)], global CPU queue size = (\d+), .*blocking tasks = (\d+), CPUs acquired = (\d+)""")

/** Whether the coroutines have work away from the screen, under way or still in line, as they tell it themselves. */
private fun worksInTheBackground(): Boolean {
    val (lines, waiting, blocking, running) = checkNotNull(WORK.find("$pool")) { "$pool" }.destructured
    return lines.any { it in '1'..'9' } || waiting != "0" || running != "0" || blocking.toInt() > heldBack.get()
}

private fun workers() = Thread.getAllStackTraces().filterKeys { it.name.startsWith("DefaultDispatcher-worker") }
    .map { (thread, stack) -> "${thread.name}\n${stack.joinToString("\n") { "  at $it" }}" }.joinToString("\n")

private val heldBack = AtomicInteger()

/** Holds back a work in the background until the test lets it go on: the only one [letPass] does not wait for. */
fun CountDownLatch.holdBack() {
    heldBack.incrementAndGet()
    try {
        await(10, TimeUnit.SECONDS)
    } finally {
        heldBack.decrementAndGet()
    }
}

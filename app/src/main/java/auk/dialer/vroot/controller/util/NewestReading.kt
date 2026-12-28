package auk.dialer.vroot.controller.util

import java.util.concurrent.atomic.AtomicInteger

/**
 * For a list read again at every change, several readings running at once: one that ends after a
 * later one would put back what has changed since, and is left aside.
 */
class NewestReading {
    private val started = AtomicInteger()
    private var shown = 0

    /** Called before reading, its result being what [show] takes. */
    fun start(): Int = started.incrementAndGet()

    @Synchronized
    fun show(reading: Int, publish: () -> Unit) {
        if (reading < shown) return
        shown = reading
        publish()
    }
}

package auk.dialer.vroot.testing

import org.junit.Assert.assertTrue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Holds back the first of several readings, which has already read when the later ones come and go. */
class SlowReading {
    private val readings = AtomicInteger()
    private val read = CountDownLatch(1)
    private val released = CountDownLatch(1)
    private val ended = CountDownLatch(1)

    fun <T> of(reading: () -> T): T {
        val first = readings.getAndIncrement() == 0
        val result = reading()
        if (!first) return result
        read.countDown()
        released.await(10, TimeUnit.SECONDS)
        return result.also { ended.countDown() }
    }

    fun waitUntilRead() = assertTrue(read.await(10, TimeUnit.SECONDS))

    /** Lets it end, and go where its result goes. */
    fun release() {
        released.countDown()
        assertTrue(ended.await(10, TimeUnit.SECONDS))
        Thread.sleep(300)
    }
}

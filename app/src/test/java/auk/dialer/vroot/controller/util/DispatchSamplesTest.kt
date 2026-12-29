package auk.dialer.vroot.controller.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DispatchSamplesTest {
    private val samples = DispatchSamples()
    private val stack = Array(200) { StackTraceElement("Example", "method$it", null, it) }

    @Test
    fun aLongMessageStopsTakingStacksAndKeepsOnlyTheTopFrames() {
        samples.begin(1)
        var captures = 0
        repeat(100) {
            samples.sample(10L + it * 4) {
                captures++
                stack
            }
        }
        val taken = samples.finish()
        assertEquals(40, captures)
        assertEquals(40, taken.size)
        for (sample in taken) assertEquals(stack.take(128), sample.toList())

        samples.begin(500)
        samples.sample(510) { stack }
        assertEquals(1, samples.finish().size)
    }

    @Test
    fun aStackArrivingAfterTheMessageEndsDoesNotCountTowardsTheNextOne() {
        samples.begin(1)
        samples.sample(10) {
            assertTrue(samples.finish().isEmpty())
            samples.begin(11)
            stack
        }
        assertTrue(samples.finish().isEmpty())
    }

    @Test
    fun idleAndFastMessagesAreLeftAloneAndEmptyStacksAreSkipped() {
        samples.sample(20) { error("idle") }
        samples.begin(30)
        samples.sample(36) { error("too early") }
        repeat(50) { samples.sample(40L + it * 4) { emptyArray() } }
        samples.sample(300) { error("capture limit") }
        assertTrue(samples.finish().isEmpty())
        samples.sample(310) { error("finished") }
    }
}

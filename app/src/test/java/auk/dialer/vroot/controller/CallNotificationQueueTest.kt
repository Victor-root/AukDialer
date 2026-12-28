package auk.dialer.vroot.controller

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallNotificationQueueTest {
    private val tasks = ArrayDeque<Runnable>()
    private val posted = mutableListOf<String>()
    private val failures = mutableListOf<RuntimeException>()
    private val queue = CallNotificationQueue<String>(
        Executor { tasks.addLast(it) },
        { value, _ -> posted.add(value) },
        { posted.add("removed") },
        { failures.add(it) }
    )

    private fun drain() {
        while (tasks.isNotEmpty()) tasks.removeFirst().run()
    }

    @Test
    fun ignoresDuplicatesAndSupersededRingingStates() {
        repeat(4) { queue.update("ringing") }
        assertEquals(1, tasks.size)
        queue.update("active")
        drain()
        queue.update("active")
        drain()
        assertEquals(listOf("active"), posted)
    }

    @Test
    fun disconnectAndRemovalOnlyEndOnceEvenWhenTheNextCallLooksIdentical() {
        queue.update("active")
        drain()
        queue.update("speaker")
        queue.end()
        queue.end()
        queue.update("speaker")
        drain()
        assertEquals(listOf("active", "removed", "speaker"), posted)
    }

    @Test
    fun aFailedPostCanBeRetried() {
        var attempts = 0
        val retry = CallNotificationQueue<String>(
            Executor { tasks.addLast(it) },
            { value, _ ->
                if (++attempts == 1) throw IllegalStateException("system busy")
                posted.add(value)
            },
            {},
            { failures.add(it) }
        )
        repeat(2) {
            retry.update("active")
            drain()
        }
        assertEquals(1, failures.size)
        assertEquals(listOf("active"), posted)
    }

    @Test
    fun hangupDuringBuildDiscardsTheStaleNotification() {
        lateinit var pending: CallNotificationQueue<String>
        pending = CallNotificationQueue(
            Executor { tasks.addLast(it) },
            { value, current ->
                pending.end()
                if (current()) posted.add(value)
            },
            { posted.add("removed") },
            { failures.add(it) }
        )
        pending.update("ringing")
        drain()
        assertEquals(listOf("removed"), posted)
    }

    @Test
    fun slowSystemPostDoesNotBlockCallControlAndCleanupRunsBeforeNextCall() {
        val worker = Executors.newSingleThreadExecutor()
        val started = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val thread = Thread.currentThread()
        val slow = CallNotificationQueue<String>(
            worker,
            { value, _ ->
                check(Thread.currentThread() !== thread)
                if (value == "answer") {
                    started.countDown()
                    check(unblock.await(5, TimeUnit.SECONDS))
                }
                posted.add(value)
            },
            { posted.add("removed") },
            { failures.add(it) }
        )
        try {
            slow.update("answer")
            assertTrue(started.await(5, TimeUnit.SECONDS))
            slow.update("obsolete")
            slow.end()
            slow.update("next call")
        } finally {
            unblock.countDown()
            worker.shutdown()
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
        }
        assertTrue(failures.isEmpty())
        assertEquals(listOf("answer", "removed", "next call"), posted)
    }
}

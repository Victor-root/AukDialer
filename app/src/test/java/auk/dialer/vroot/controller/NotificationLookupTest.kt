package auk.dialer.vroot.controller

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationLookupTest {
    @Test
    fun repeatedAudioAndNotificationUpdatesReuseOneBackgroundLookup() = runBlocking {
        val owner = Thread.currentThread()
        val ready = CompletableDeferred<Unit>()
        val lookup = NotificationLookup<String, String>(this)
        val load = {
            assertTrue(Thread.currentThread() !== owner)
            "caller"
        }
        assertNull(lookup.getOrLoad("a", load) { ready.complete(Unit) })
        assertNull(lookup.getOrLoad("a", { error("duplicate lookup") }) {})
        withTimeout(5000) { ready.await() }
        assertEquals("caller", lookup.getOrLoad("a", { error("unexpected reload") }) {})
        lookup.clear()
    }

    @Test
    fun anOutdatedCallerStaysShownUntilFoundAgain() = runBlocking {
        val lookup = NotificationLookup<String, String>(this)
        val first = CompletableDeferred<Unit>()
        lookup.getOrLoad("a", { "number" }) { first.complete(Unit) }
        withTimeout(5000) { first.await() }
        lookup.outdate()
        val second = CompletableDeferred<Unit>()
        assertEquals("number", lookup.getOrLoad("a", { "Alice" }) { second.complete(Unit) })
        withTimeout(5000) { second.await() }
        assertEquals("Alice", lookup.getOrLoad("a", { error("unexpected reload") }) {})
        lookup.clear()
    }

    @Test
    fun anOldLookupCannotReplaceANewCallerOrRefreshAfterHangup() = runBlocking {
        val lookup = NotificationLookup<String, String>(this)
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val ready = CompletableDeferred<Unit>()
        val updates = mutableListOf<String>()
        lookup.getOrLoad("first", {
            started.complete(Unit)
            release.await(5, TimeUnit.SECONDS)
            "old"
        }) { updates.add("stale") }
        try {
            withTimeout(5000) { started.await() }
            assertNull(lookup.getOrLoad("next", { "new" }) {
                updates.add("new")
                ready.complete(Unit)
            })
            withTimeout(5000) { ready.await() }
        } finally {
            release.countDown()
        }
        assertEquals("new", lookup.getOrLoad("next", { error("reload") }) {})
        lookup.clear()
        assertNull(lookup.getOrLoad("next", { "another call" }) { updates.add("late") })
        lookup.clear()
        coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
        assertEquals(listOf("new"), updates)
    }
}

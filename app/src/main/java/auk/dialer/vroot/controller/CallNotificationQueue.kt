package auk.dialer.vroot.controller

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference

/**
 * Called on the service main thread. The executor is serial and outlives a service binding, so a
 * blocked Binder call cannot delay Telecom callbacks or publish after its cleanup has run.
 */
internal class CallNotificationQueue<T : Any>(
    private val executor: Executor,
    private val publish: (value: T, stillCurrent: () -> Boolean) -> Unit,
    private val remove: () -> Unit,
    private val failed: (RuntimeException) -> Unit
) {
    // Identity matters when the same call goes from A to B and back to A during a slow build.
    private class Request<T>(val value: T)
    private val latest = AtomicReference<Request<T>?>(null)
    private var open = false

    fun update(value: T) {
        if (latest.get()?.value == value) return
        val request = Request(value)
        open = true
        latest.set(request)
        executor.execute {
            if (latest.get() !== request) return@execute
            try {
                publish(value) { latest.get() === request }
            } catch (e: RuntimeException) {
                // A later callback with the same content should be able to retry.
                latest.compareAndSet(request, null)
                failed(e)
            }
        }
    }

    fun end() {
        if (!open) return
        open = false
        latest.set(null)
        // Do not conflate a stop with a new call, even if it arrives while notify() is blocked.
        executor.execute {
            try {
                remove()
            } catch (e: RuntimeException) {
                failed(e)
            }
        }
    }
}

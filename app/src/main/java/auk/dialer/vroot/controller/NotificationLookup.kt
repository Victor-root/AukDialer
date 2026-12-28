package auk.dialer.vroot.controller

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One visible call notification. Read and invalidate on the service's main thread. Identical
 * updates share the work, including an unsuccessful contact match. A replaced call cannot publish
 * its identity even when the old provider query ignores cancellation.
 */
internal class NotificationLookup<K : Any, V : Any>(private val scope: CoroutineScope) {
    private var key: K? = null
    private var value: V? = null
    private var job: Job? = null
    private var outdated = false

    fun getOrLoad(request: K, load: () -> V, refresh: () -> Unit): V? {
        if (key == request && !outdated) return value
        // What was found for this caller stays shown until it is found again.
        if (key != request) value = null
        job?.cancel()
        key = request
        outdated = false
        job = scope.launch {
            val result = withContext(Dispatchers.IO) { load() }
            if (key == request) {
                value = result
                refresh()
            }
        }
        return value
    }

    /** Has the next read look the caller up again. */
    fun outdate() {
        outdated = true
    }

    fun clear() {
        job?.cancel()
        job = null
        key = null
        value = null
    }
}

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

    fun getOrLoad(request: K, load: () -> V, refresh: () -> Unit): V? {
        if (key == request) return value
        clear()
        key = request
        job = scope.launch {
            val result = withContext(Dispatchers.IO) { load() }
            if (key == request) {
                value = result
                refresh()
            }
        }
        return null
    }

    fun clear() {
        job?.cancel()
        job = null
        key = null
        value = null
    }
}

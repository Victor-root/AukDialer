package auk.dialer.vroot.controller.util

import auk.dialer.vroot.controller.journal.moment
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.modal.db.NumberTagDao
import auk.dialer.vroot.modal.db.NumberTagEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** The colours a tag can take, as seeds: a few far apart, from the app's palette. */
val NumberTagColors: List<Int> = listOf(
    0xFFD32F2F, 0xFFFF9800, 0xFFE6C400, 0xFF4CAF50, 0xFF009688,
    0xFF2196F3, 0xFF3F51B5, 0xFFE91E63, 0xFF795548
).map { it.toInt() }

/** How long a new tag lasts. */
enum class NumberTagDuration(val millis: Long?) {
    Forever(null),
    Day(TimeUnit.DAYS.toMillis(1)),
    Week(TimeUnit.DAYS.toMillis(7)),
    Month(TimeUnit.DAYS.toMillis(30))
}

/**
 * Tags set on numbers that are not contacts, kept in memory once read: the call log reads one per
 * row. A tag past its end is never returned, and is dropped from the database on the next read.
 * Reading and changing them wait for one another, or a reading would undo a change made meanwhile.
 */
class NumberTagStore(private val dao: NumberTagDao) {
    private val _tags = MutableStateFlow<List<NumberTagEntity>?>(null)

    /** Every tag, expired ones included until the next load; read them through [find]. */
    val tags: StateFlow<List<NumberTagEntity>?> = _tags.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Does [change] away from the main thread, to its end even if the screen that asks for it closes. */
    fun edit(change: NumberTagStore.() -> Unit) {
        scope.launch { change() }
    }

    /** Reads the tags from the database. Off the main thread. */
    @Synchronized
    fun load(): List<NumberTagEntity> {
        _tags.value?.let { return it }
        dao.deleteExpired(System.currentTimeMillis())
        return dao.getAll().also {
            _tags.value = it
            Journal.note { "tags: ${it.size} read, ${it.count { tag -> tag.expiresAt != null }} with an end" }
        }
    }

    fun find(number: String?, now: Long = System.currentTimeMillis()): NumberTagEntity? =
        (_tags.value ?: load()).tagFor(number, now)

    /** Off the main thread. A null [duration] keeps the end the number's tag already has. */
    @Synchronized
    fun set(number: String, label: String, duration: NumberTagDuration?, color: Int?) {
        val now = System.currentTimeMillis()
        val existing = load().tagFor(number, now)
        existing?.let { dao.delete(it.number) }
        val expiresAt = if (duration == null) existing?.expiresAt else duration.millis?.let { now + it }
        val tag = NumberTagEntity(number, label.trim(), expiresAt, color)
        dao.upsert(tag)
        Journal.note { "tags: one ${if (existing != null) "changed" else "added"}, ${expiresAt?.let { "until ${moment(it)}" } ?: "without an end"}" }
        _tags.value = load().filterNot { it.number == existing?.number || it.number == number } + tag
    }

    /** Off the main thread. */
    @Synchronized
    fun remove(number: String) {
        val existing = load().tagFor(number, System.currentTimeMillis()) ?: return
        dao.delete(existing.number)
        Journal.note { "tags: one removed" }
        _tags.value = load().filterNot { it.number == existing.number }
    }
}

fun List<NumberTagEntity>.tagFor(number: String?, now: Long = System.currentTimeMillis()): NumberTagEntity? {
    if (number.isNullOrEmpty()) return null
    return firstOrNull { it.isActive(now) && areNumbersEqual(it.number, number) }
}

fun NumberTagEntity.isActive(now: Long = System.currentTimeMillis()): Boolean = expiresAt == null || expiresAt > now

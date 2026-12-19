package auk.dialer.vroot.controller.util

import auk.dialer.vroot.modal.db.NumberTagDao
import auk.dialer.vroot.modal.db.NumberTagEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.TimeUnit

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
 */
class NumberTagStore(private val dao: NumberTagDao) {
    private val _tags = MutableStateFlow<List<NumberTagEntity>?>(null)

    /** Every tag, expired ones included until the next load; read them through [find]. */
    val tags: StateFlow<List<NumberTagEntity>?> = _tags.asStateFlow()

    /** Reads the tags from the database. Off the main thread. */
    fun load(): List<NumberTagEntity> {
        _tags.value?.let { return it }
        dao.deleteExpired(System.currentTimeMillis())
        return dao.getAll().also { _tags.value = it }
    }

    fun find(number: String?, now: Long = System.currentTimeMillis()): NumberTagEntity? =
        (_tags.value ?: load()).tagFor(number, now)

    /** Off the main thread. A null [duration] keeps the end the number's tag already has. */
    fun set(number: String, label: String, duration: NumberTagDuration?) {
        val now = System.currentTimeMillis()
        val existing = load().tagFor(number, now)
        existing?.let { dao.delete(it.number) }
        val expiresAt = if (duration == null) existing?.expiresAt else duration.millis?.let { now + it }
        val tag = NumberTagEntity(number, label.trim(), expiresAt)
        dao.upsert(tag)
        _tags.value = load().filterNot { it.number == existing?.number || it.number == number } + tag
    }

    /** Off the main thread. */
    fun remove(number: String) {
        val existing = load().tagFor(number, System.currentTimeMillis()) ?: return
        dao.delete(existing.number)
        _tags.value = load().filterNot { it.number == existing.number }
    }
}

fun List<NumberTagEntity>.tagFor(number: String?, now: Long = System.currentTimeMillis()): NumberTagEntity? {
    if (number.isNullOrEmpty()) return null
    return firstOrNull { it.isActive(now) && areNumbersEqual(it.number, number) }
}

fun NumberTagEntity.isActive(now: Long = System.currentTimeMillis()): Boolean = expiresAt == null || expiresAt > now

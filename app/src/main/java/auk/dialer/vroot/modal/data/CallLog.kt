package auk.dialer.vroot.modal.data

import android.provider.CallLog
import auk.dialer.vroot.controller.util.areNumbersEqual
import auk.dialer.vroot.controller.util.numberMatchKey
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
data class CallLogEntry(
    val id: Long,
    val number: String,
    val name: String?,
    val type: Int,
    val date: Long,
    val duration: Long,
    val photoUri: String?,
    val contactId: String?,
    val simLabel: String? = null,
    val isBlocked: Boolean = false,
    val types: List<Int> = emptyList(),
    val ids: List<Long> = emptyList(),
    /** A call with a hidden contact: shown under its number alone, or only on the contact's page. */
    val isHiddenContact: Boolean = false,
    /** Why there is no number, for a caller who left none: the call log's own values. */
    val presentation: Int = CallLog.Calls.PRESENTATION_ALLOWED
) {
    val count: Int get() = types.size.coerceAtLeast(1)
}

/** The numbers of these calls when none is a contact's or withheld: they can then be tagged together. */
fun Collection<CallLogEntry>.taggableNumbers(): List<String> =
    if (isEmpty() || any { it.number.isEmpty() || it.contactId != null }) emptyList()
    else map { it.number }.distinct()

/**
 * Folds back-to-back calls with the same number on the same day into one row, the newest call's,
 * which carries the types and ids of all of them. A row never spans days: the list files each row
 * under its day, which would hide the earlier calls under a later date. For the recents list only:
 * anything that shows, deletes or saves individual calls works on the calls themselves.
 */
fun List<CallLogEntry>.groupedConsecutive(): List<CallLogEntry> {
    val zone = ZoneId.systemDefault()
    fun dayOf(entry: CallLogEntry): LocalDate = Instant.ofEpochMilli(entry.date).atZone(zone).toLocalDate()
    val grouped = mutableListOf<CallLogEntry>()
    for (call in this) {
        val last = grouped.lastOrNull()
        if (last != null && last.number == call.number && last.name == call.name && dayOf(last) == dayOf(call)) {
            grouped[grouped.lastIndex] = last.copy(types = last.types + call.types, ids = last.ids + call.ids)
        } else {
            grouped += call
        }
    }
    return grouped
}

/**
 * One row per contact, or per number for a caller who is not one, the newest call's, which carries
 * the types and ids of all of them. For the recents list only, like [groupedConsecutive]. Meant for
 * calls newest first.
 */
fun List<CallLogEntry>.foldedByCaller(): List<CallLogEntry> {
    val folded = LinkedHashMap<String, CallLogEntry>()
    for (call in this) {
        val key = call.contactId ?: call.number
        val first = folded[key]
        folded[key] = if (first == null) call else first.copy(types = first.types + call.types, ids = first.ids + call.ids)
    }
    return folded.values.toList()
}

/**
 * The log looked up by contact and by number, built off the main thread when the log loads: one
 * person's calls, filtered from the whole log as their page opened, took milliseconds on a long log
 * and stalled the page as it slid in.
 */
class CallLogIndex(private val calls: List<CallLogEntry> = emptyList()) {
    private val byContact = HashMap<String, MutableList<Int>>()
    private val byNumber = HashMap<String, MutableList<Int>>()

    init {
        calls.forEachIndexed { index, call ->
            call.contactId?.let { byContact.getOrPut(it) { mutableListOf() }.add(index) }
            byNumber.getOrPut(numberMatchKey(call.number)) { mutableListOf() }.add(index)
        }
    }

    /** In log order, the calls of [contactId] and those with one of [numbers]. */
    fun callsOf(contactId: String?, numbers: Collection<String>): List<CallLogEntry> {
        val found = java.util.TreeSet<Int>()
        contactId?.let { byContact[it]?.let(found::addAll) }
        for (number in numbers) {
            val key = numberMatchKey(number)
            // A number too short for a key could match any call: those are all checked.
            val candidates = if (key.isEmpty()) calls.indices else byNumber[key].orEmpty() + byNumber[""].orEmpty()
            for (index in candidates) {
                if (index !in found && areNumbersEqual(calls[index].number, number)) found += index
            }
        }
        return found.map(calls::get)
    }
}

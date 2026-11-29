package auk.dialer.vroot.controller.util

import auk.dialer.vroot.modal.data.Contact

/**
 * A contact with what a search compares worked out once: its name, nickname and company without
 * accents, as letters and as dial pad keys, and the digits of its numbers in both their +33 and 0
 * forms. A search then only compares: working these out again for every contact at every key
 * typed held up the frames of a long contact list.
 */
class SearchableContact(val contact: Contact) {
    private val texts = listOfNotNull(contact.name, contact.nickname, contact.company).map { it.withoutAccents() }
    private val lowercaseTexts = texts.map { it.lowercase() }
    private val keys = texts.map(::dialPadKeys)
    private val numberDigits = contact.phoneNumbers.flatMap { listOf(it.digits(), toNationalFrenchNumber(it).digits()) }

    /** Its name, nickname or company contains [query] whatever the accents and case, or one of its numbers its digits. */
    fun matches(query: String): Boolean {
        val plainQuery = query.withoutAccents().lowercase()
        return lowercaseTexts.any { it.contains(plainQuery) } || matchesNumber(query)
    }

    /**
     * One of its numbers contains the digits dialled, or, [byLetters], a word of its name, nickname
     * or company starts with the letters the keys pressed carry, "527" finding "Lars".
     */
    fun matchesDialled(query: String, byLetters: Boolean): Boolean =
        matchesNumber(query) || (byLetters && keys.any { keysStartWord(it, query) })

    private fun matchesNumber(query: String): Boolean {
        val queryDigits = query.digits()
        return queryDigits.isNotEmpty() && numberDigits.any { it.contains(queryDigits) }
    }
}

private fun String.digits(): String = filter { it.isDigit() }

private fun isSeparator(c: Char) = c == ' ' || c == '-' || c == '.' || c == '_' || c == '\''

/** The key each character sits on, accented letters on their base letter's; separators kept, anything else on none. */
private fun dialPadKeys(text: String): String = buildString(text.length) {
    for (c in text) append(if (isSeparator(c)) c else keyOf(c))
}

private fun keyOf(c: Char): Char = when (c.uppercaseChar()) {
    'A', 'B', 'C' -> '2'
    'D', 'E', 'F' -> '3'
    'G', 'H', 'I' -> '4'
    'J', 'K', 'L' -> '5'
    'M', 'N', 'O' -> '6'
    'P', 'Q', 'R', 'S' -> '7'
    'T', 'U', 'V' -> '8'
    'W', 'X', 'Y', 'Z' -> '9'
    in '0'..'9' -> c
    else -> NO_KEY
}

private const val NO_KEY = '\u0000'

/** Whether [query] is pressed by a word of [keys] from its start, separators inside it skipped. */
private fun keysStartWord(keys: String, query: String): Boolean {
    if (query.isEmpty()) return false
    for (start in keys.indices) {
        if (start > 0 && !isSeparator(keys[start - 1])) continue
        var q = 0
        var k = start
        while (q < query.length && k < keys.length) {
            if (isSeparator(keys[k])) {
                k++
                continue
            }
            if (keys[k] != query[q]) break
            q++
            k++
        }
        if (q == query.length) return true
    }
    return false
}

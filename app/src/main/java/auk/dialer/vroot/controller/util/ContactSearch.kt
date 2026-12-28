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
    private val pinyin = texts.mapNotNull(PinyinKeys::from)
    private val numberDigits = contact.phoneNumbers.map { listOf(it.digits(), toNationalFrenchNumber(it).digits()) }

    /** Its name, nickname or company contains [query] whatever the accents and case, or one of its numbers its digits. */
    fun matches(query: String): Boolean = isNamed(query) || matchesNumber(query)

    /**
     * One of its numbers contains the digits dialled, or, [byLetters], a word of its name, nickname
     * or company starts with the letters the keys pressed carry, "527" finding "Lars".
     */
    fun matchesDialled(query: String, byLetters: Boolean): Boolean =
        matchesNumber(query) || (byLetters && isSpelled(query))

    /** The one of its numbers to show and call when [matches] finds it. */
    fun numberFound(query: String): String? = numberFor(query, foundByName = isNamed(query))

    /** The one of its numbers to show and call when [matchesDialled] finds it. */
    fun numberDialled(query: String, byLetters: Boolean): String? = numberFor(query, foundByName = byLetters && isSpelled(query))

    /** The number being typed, else its first one if it was looked for by name. */
    private fun numberFor(query: String, foundByName: Boolean): String? {
        val digits = query.digits()
        fun numberThat(holds: (String) -> Boolean) =
            if (digits.isEmpty()) null else contact.phoneNumbers.getOrNull(numberDigits.indexOfFirst { it.any(holds) })
        return numberThat { it.startsWith(digits) }
            ?: (if (foundByName) null else numberThat { it.contains(digits) })
            ?: contact.phoneNumbers.firstOrNull()
    }

    private fun isNamed(query: String): Boolean {
        val plainQuery = query.withoutAccents().lowercase()
        return lowercaseTexts.any { it.contains(plainQuery) }
    }

    private fun isSpelled(query: String): Boolean =
        keys.any { keysStartWord(it, query) } || pinyin.any { it.matches(query) }

    private fun matchesNumber(query: String): Boolean {
        val queryDigits = query.digits()
        return queryDigits.isNotEmpty() && numberDigits.any { forms -> forms.any { it.contains(queryDigits) } }
    }
}

private fun String.digits(): String = filter { it.isDigit() }

internal fun isDialPadSeparator(c: Char) = c == ' ' || c == '-' || c == '.' || c == '_' || c == '\''

/** The key each character sits on, accented letters on their base letter's; separators kept, anything else on none. */
internal fun dialPadKeys(text: String): String = buildString(text.length) {
    for (c in text) append(if (isDialPadSeparator(c)) c else keyOf(c))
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
        if (start > 0 && !isDialPadSeparator(keys[start - 1])) continue
        var q = 0
        var k = start
        while (q < query.length && k < keys.length) {
            if (isDialPadSeparator(keys[k])) {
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

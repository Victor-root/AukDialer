package auk.dialer.vroot.controller.util

/**
 * Each Han character can contribute either a whole syllable or its initial, in any of its
 * readings. A Latin word or digit run contributes its usual dial pad keys as a single unit.
 * A search can start at any syllable and stop partway through the last.
 */
internal class PinyinKeys private constructor(private val units: List<Array<String>>) {
    private val maxDigits = units.sumOf { choices -> choices.maxOfOrNull { it.length } ?: 0 }

    fun matches(query: String): Boolean {
        if (query.isEmpty() || query.length > maxDigits) return false

        // Work backwards. At each unit, suffix[q] says whether the rest of the name can
        // match query[q..]. Reading larger offsets before overwriting them lets us use
        // one row, without enumerating combinations of readings for a long name.
        val suffix = BooleanArray(query.length + 1)
        suffix[query.length] = true
        for (i in units.indices.reversed()) {
            for (q in query.indices) {
                suffix[q] = units[i].any { keys ->
                    val count = minOf(keys.length, query.length - q)
                    suffix[q + count] && query.regionMatches(q, keys, 0, count)
                }
            }
            if (suffix[0]) return true
        }
        return false
    }

    companion object {
        // Include supplementary ideographs (two UTF-16 units) and the GBK private-use
        // characters in pinyin-data. Ordinary Latin contact lists never load the index.
        private fun isHan(code: Int) = code == 0x3007 || code in 0x3400..0x4dbf ||
            code in 0x4e00..0x9fff || code in 0xe815..0xe86f ||
            code in 0xf900..0xfaff || code in 0x20000..0x323af

        fun from(text: String): PinyinKeys? {
            if (text.none { it.code >= 0x3007 }) return null
            val units = mutableListOf<Array<String>>()
            var found = false
            var start = 0
            var i = 0
            while (i < text.length) {
                val code = text.codePointAt(i)
                val han = isHan(code)
                val next = i + Character.charCount(code)
                if (han || isDialPadSeparator(text[i])) {
                    if (start < i) units.add(arrayOf(dialPadKeys(text.substring(start, i))))
                    if (han) {
                        found = true
                        // An unlisted character breaks the current match.
                        units.add(readings[code] ?: emptyArray())
                    }
                    start = next
                }
                i = next
            }
            if (!found) return null
            if (start < i) units.add(arrayOf(dialPadKeys(text.substring(start, i))))
            return PinyinKeys(units)
        }

        // Each line pairs all possible spellings with the characters sharing them.
        private val readings by lazy {
            val table = HashMap<Int, Array<String>>()
            PinyinKeys::class.java.getResourceAsStream("/pinyin/keys.txt")?.bufferedReader()?.useLines { lines ->
                for (line in lines) {
                    val choices = line.substringBefore(' ').split(',')
                        .flatMap { listOf(it, it.take(1)) }.distinct().toTypedArray()
                    line.substringAfter(' ').codePoints().forEach { code -> table[code] = choices }
                }
            }
            table
        }
    }
}

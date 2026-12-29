package auk.dialer.vroot.controller.util

import auk.dialer.vroot.modal.data.Contact
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinKeysTest {
    private fun contact(name: String) = SearchableContact(Contact(id = "1", name = name))

    private fun SearchableContact.finds(vararg queries: String) {
        for (query in queries) {
            assertTrue("${contact.name} should match $query", matchesDialled(query, byLetters = true))
        }
    }

    @Test
    fun matchesInitialsFullSyllablesAndMixedPrefixes() {
        val zhangSan = contact("张三")
        zhangSan.finds("97", "94264726", "942647", "9726", "9426472", "726")
        assertFalse(zhangSan.matchesDialled("4264", true)) // Inside a syllable
        assertFalse(zhangSan.matchesDialled("942647267", true))
        assertFalse(zhangSan.matchesDialled("", true))
        assertFalse(zhangSan.matchesDialled("*97#", true))
    }

    @Test
    fun supportsTraditionalCharactersAndMultipleReadingsWithoutTones() {
        contact("張三").finds("97", "94264726")
        contact("重庆").finds("27", "246647464", "97", "946647464") // chong/zhong + qing
        contact("单明").finds("76464", "74266464", "3266464") // shan/dan + ming
        contact("吕布").finds("5828") // lü + bu
    }

    @Test
    fun everyIndexedCharacterMatchesAllItsSpellings() {
        val seen = mutableSetOf<Int>()
        val stream = checkNotNull(javaClass.getResourceAsStream("/pinyin/keys.txt"))
        stream.bufferedReader().forEachLine { line ->
            val keys = line.substringBefore(' ').split(',')
            line.substringAfter(' ').codePoints().forEach { code ->
                assertTrue(seen.add(code))
                val name = String(Character.toChars(code))
                val index = checkNotNull(PinyinKeys.from(name)) { name }
                for (query in keys) assertTrue(name, index.matches(query))
            }
        }
        assertTrue(seen.size >= 44000)
    }

    @Test
    fun supplementaryCharactersAndSurnames() {
        contact("𠀀三").finds("43726", "47")
        contact("解明").finds("9436464", "5436464")
        contact("欧阳").finds("69", "689264")
    }

    @Test
    fun aNameMatchPicksTheRightNumber() {
        val name = SearchableContact(Contact("1", "张三", phoneNumbers = listOf("1122", "3397")))
        org.junit.Assert.assertEquals("1122", name.numberDialled("97", true))
        org.junit.Assert.assertEquals("3397", name.numberDialled("97", false))
    }

    @Test
    fun handlesLatinWordsDigitsAndSeparatorsNextToChinese() {
        contact("Tom张-三").finds("86697", "86694264", "97")
        contact("张三A2").finds("9722", "72622", "22")
        contact("张 三").finds("97")
        val unknown = contact("张桛三")
        assertFalse(unknown.matchesDialled("97", true))
        unknown.finds("726")
    }

    @Test
    fun searchesEachFieldSeparatelyAndRespectsTheDialPadSwitch() {
        val entry = SearchableContact(
            Contact("1", "王明", nickname = "小李", company = "中国银行", phoneNumbers = listOf("+33 6 11 22 33 44"))
        )
        entry.finds("96", "95", "942654", "94664486", "9494")
        assertFalse(entry.matchesDialled("9695", true))
        assertFalse(entry.matchesDialled("95", false))
        assertFalse(entry.matchesDialled("942654", false))
        assertTrue(entry.matchesDialled("0611", false))
        assertTrue(entry.matchesDialled("2233", false))
        assertTrue(entry.matches("小李"))
        assertFalse(entry.matches("942654"))
    }

    @Test
    fun keepsLatinWordBoundariesAndAccentFolding() {
        val entry = contact("Hélène-Lars")
        entry.finds("435363", "527", "435363527")
        assertFalse(entry.matchesDialled("353", true))
        assertTrue(entry.matches("helene"))
    }

    @Test
    fun longAmbiguousNamesDoNotRequireEveryReadingCombination() {
        val entry = contact("重".repeat(80))
        entry.finds("29".repeat(40))
        assertFalse(entry.matchesDialled("29".repeat(40) + "5", true))
    }
}

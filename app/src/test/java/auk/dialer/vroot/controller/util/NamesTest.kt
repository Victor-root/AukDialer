package auk.dialer.vroot.controller.util

import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.sortingLastName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class NamesTest {
    private fun contact(name: String, vararg numbers: String, nickname: String? = null, company: String? = null) =
        Contact(id = name, name = name, phoneNumbers = numbers.toList(), nickname = nickname, company = company)

    private fun call(number: String, name: String? = null) =
        CallLogEntry(id = 1, number = number, name = name, type = 1, date = 0, duration = 0, photoUri = null, contactId = null)

    @Test
    fun accentsAreLeftOutOfTheComparison() {
        assertEquals("Helene Francois", "Hélène François".withoutAccents())
        assertEquals("Nguyen", "Nguyễn".withoutAccents())
        assertEquals("plain", "plain".withoutAccents())
    }

    @Test
    fun aNameIsFiledUnderItsFirstLetterWithoutAccent() {
        assertEquals('E', indexLetter("Élodie"))
        assertEquals('A', indexLetter("alice"))
        assertEquals('#', indexLetter("3M"))
        assertEquals('#', indexLetter("+33612345678"))
        assertEquals('#', indexLetter(""))
        assertEquals('Ж', indexLetter("жанна"))
    }

    @Test
    fun namesSortWithTheirAccentsAndCaseLeftOut() {
        assertEquals(listOf("alice", "Élan", "Eric", "Zoé"), listOf("Zoé", "Eric", "Élan", "alice").sortedWith(nameCollator()))
    }

    @Test
    fun callsWithoutANameComeLastUnderTheHash() {
        val calls = listOf(call("0700000000"), call("0612345678", "Zoé"), call("0600000000"), call("1", "Émile Durand"), call("2", "alice Zola"))
        val grouped = calls.groupedByInitial(byLastName = false)
        assertEquals(listOf("A", "E", "Z", "#"), grouped.keys.toList())
        assertEquals(listOf("0600000000", "0700000000"), grouped.getValue("#").map { it.number })
    }

    @Test
    fun byLastNameTheLastWordDecides() {
        val calls = listOf(call("1", "Émile Durand"), call("2", "alice Zola"), call("3", "Bob"))
        assertEquals(listOf("B", "D", "Z"), calls.groupedByInitial(byLastName = true).keys.toList())
        assertEquals(listOf("A", "B", "E"), calls.groupedByInitial(byLastName = false).keys.toList())
    }

    @Test
    fun aNameThatIsOnlyTheNumberOrBlankIsNoName() {
        val calls = listOf(call("0612345678", "0612345678"), call("0700000000", "  "), call("1", " Alice "))
        val grouped = calls.groupedByInitial(byLastName = false)
        assertEquals(listOf("A", "#"), grouped.keys.toList())
        assertEquals(2, grouped.getValue("#").size)
    }

    @Test
    fun aNamedCallerStartingWithADigitJoinsTheHashAfterTheLetters() {
        val grouped = listOf(call("1", "3M"), call("2", "Zoé"), call("3")).groupedByInitial(byLastName = false)
        assertEquals(listOf("Z", "#"), grouped.keys.toList())
        assertEquals(listOf("3M", null), grouped.getValue("#").map { it.name })
    }

    @Test
    fun theLineUnderANameIsTheCompanyElseTheNickname() {
        assertEquals("Acme", contact("Alice", nickname = "Lili", company = "Acme").subtitle)
        assertEquals("Lili", contact("Alice", nickname = "Lili", company = " ").subtitle)
        assertNull(contact("Alice", nickname = "").subtitle)
    }

    @Test
    fun aContactIsFiledByItsLastNameElseTheLastWordOfItsName() {
        assertEquals("de la Tour", contact("Jean de la Tour").copy(familyName = "de la Tour").sortingLastName())
        assertEquals("Tour", contact("Jean de la Tour").sortingLastName())
        assertEquals("Jean", contact("Jean").sortingLastName())
    }

    @Test
    fun aSearchFindsANameWhateverItsAccentsAndCase() {
        val helene = contact("Hélène Martin", nickname = "Léna", company = "Société Générale")
        for (query in listOf("helene", "HÉLÈNE", "mart", "lena", "generale", "ne ma")) assertTrue(query, helene.matchesSearch(query))
        assertFalse(helene.matchesSearch("paul"))
        assertTrue("an empty search shows everyone", helene.matchesSearch(""))
    }

    @Test
    fun aSearchFindsANumberInEitherForm() {
        val alice = contact("Alice", "+33 6 12 34 56 78")
        for (query in listOf("0612", "06 12 34", "+33612", "5678", "33 6 12")) assertTrue(query, alice.matchesSearch(query))
        assertFalse(alice.matchesSearch("0712"))
        assertFalse("letters alone are no number", alice.matchesSearch("bob"))
    }

    @Test
    fun theDialPadFindsANumber() {
        val alice = SearchableContact(contact("Alice", "+33612345678"))
        assertTrue(alice.matchesDialled("0612", byLetters = false))
        assertTrue(alice.matchesDialled("456", byLetters = false))
        assertFalse(alice.matchesDialled("0613", byLetters = false))
        assertFalse(alice.matchesDialled("", byLetters = true))
    }

    @Test
    fun theDialPadFindsANameByItsLettersFromTheStartOfAWord() {
        val lars = SearchableContact(contact("Hélène Lars-Ünal", nickname = "O'Neil", company = "3M France"))
        for (keys in listOf("435", "527", "5277862", "86", "66", "6634", "36", "3637262")) assertTrue(keys, lars.matchesDialled(keys, byLetters = true))
        assertTrue("from one word into the next", lars.matchesDialled("435363527", byLetters = true))
        assertFalse("more keys than letters", lars.matchesDialled("527786259", byLetters = true))
        assertFalse("the middle of a word", lars.matchesDialled("353", byLetters = true))
        assertFalse("letters turned off", lars.matchesDialled("435", byLetters = false))
    }

    @Test
    fun theNumberTypedIsTheOneGiven() {
        // 527 spells Lars.
        val lars = SearchableContact(contact("Lars", "0612345678", "+33476527001", "0799990612"))
        for ((typed, given) in mapOf("0476" to "+33476527001", "+33 4 76" to "+33476527001", "0799" to "0799990612", "0612" to "0612345678", "7001" to "+33476527001")) {
            assertEquals(typed, given, lars.numberDialled(typed, byLetters = true))
            assertEquals(typed, given, lars.numberFound(typed))
        }
        assertEquals("looked for by name", "0612345678", lars.numberDialled("527", byLetters = true))
        assertEquals("letters turned off", "+33476527001", lars.numberDialled("527", byLetters = false))
        assertEquals("0612345678", lars.numberFound("lar"))
        assertEquals("the digits of a name", "0612345678", SearchableContact(contact("Garage 7001", "0612345678", "0476527001")).numberFound("Garage 7001"))
        assertNull(SearchableContact(contact("Lars")).numberFound("lars"))
    }

    @Test
    fun everyLetterSitsOnItsKey() {
        val keys = mapOf(
            '2' to "abc", '3' to "def", '4' to "ghi", '5' to "jkl", '6' to "mno", '7' to "pqrs", '8' to "tuv", '9' to "wxyz"
        )
        for ((key, letters) in keys) for (letter in letters) {
            val found = ('0'..'9').filter { SearchableContact(contact("$letter")).matchesDialled("$it", byLetters = true) }
            assertEquals("$letter", listOf(key), found)
        }
        for (digit in '0'..'9') assertTrue(SearchableContact(contact("$digit")).matchesDialled("$digit", byLetters = true))
        assertFalse("a sign on no key", SearchableContact(contact("&co")).matchesDialled("26", byLetters = true))
    }
}

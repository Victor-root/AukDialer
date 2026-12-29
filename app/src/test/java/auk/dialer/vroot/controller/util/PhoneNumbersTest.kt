package auk.dialer.vroot.controller.util

import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.testing.app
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
class PhoneNumbersTest {

    @Test
    fun aFrenchNumberReadsTheSameHoweverItArrived() {
        for (written in listOf("0612345678", "+33612345678", "0033612345678", "+33 6 12 34 56 78", "+33-6.12.34(56)78", "+33 (0)6 12 34 56 78")) {
            assertEquals(written, "06 12 34 56 78", formatPhoneNumber(written))
        }
    }

    @Test
    fun aForeignNumberKeepsItsCountryCode() {
        assertEquals("+49 1511 2345678", formatPhoneNumber("+4915112345678"))
        assertEquals("+1 202-555-0143", formatPhoneNumber("+12025550143"))
    }

    @Test
    fun whatCannotBeFormattedStaysAsItIs() {
        assertEquals("3179", formatPhoneNumber("3179"))
        assertEquals("*#06#", formatPhoneNumber("*#06#"))
        assertEquals("", formatPhoneNumber(""))
        assertEquals("ORANGE", formatPhoneNumber("ORANGE"))
    }

    @Test
    fun aNumberFormattedTwiceComesBackTheSame() {
        assertEquals(formatPhoneNumber("+33476000001"), formatPhoneNumber("+33476000001"))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun theFormatIsThatOfThePhonesCountry() {
        assertEquals("(202) 555-0143", formatPhoneNumber("2025550143"))
        // Also read as French a moment ago in this process: the country is part of what is remembered.
        assertEquals("0612345678", formatPhoneNumber("0612345678"))
    }

    @Test
    fun onlyFrenchPrefixesAreFoldedToZero() {
        assertEquals("0612345678", toNationalFrenchNumber("+33 6 12 34 56 78"))
        assertEquals("0612345678", toNationalFrenchNumber("0033612345678"))
        assertEquals("+34 612 34 56 78", toNationalFrenchNumber("+34 612 34 56 78"))
        assertEquals("06 12 34 56 78", toNationalFrenchNumber("06 12 34 56 78"))
        assertEquals("0332123456", toNationalFrenchNumber("0332123456"))
    }

    @Test
    fun bothFormsOfANumberShareTheirLookupKey() {
        assertEquals("0612345678", phoneLookupKey("+33612345678"))
        assertEquals("0612345678", phoneLookupKey("06 12 34 56 78"))
        assertEquals("0612345678", phoneLookupKey("+33 (0)6 12 34 56 78"))
        assertEquals("3179", phoneLookupKey("3179"))
        assertEquals("5112345678", phoneLookupKey("+4915112345678"))
        assertFalse(phoneLookupKey("0612345678") == phoneLookupKey("0612345679"))
    }

    @Test
    fun theSameLineIsRecognisedWhateverItsForm() {
        assertTrue(areNumbersEqual("0612345678", "+33612345678"))
        assertTrue(areNumbersEqual("06 12 34 56 78", "0612345678"))
        assertTrue(areNumbersEqual("3179", "3179"))
        assertFalse(areNumbersEqual("0612345678", "0712345678"))
        assertFalse(areNumbersEqual("0612345678", "0612345679"))
        assertFalse(areNumbersEqual("3179", "3170"))
    }

    @Test
    fun noNumberEqualsNothing() {
        assertFalse(areNumbersEqual(null, "0612345678"))
        assertFalse(areNumbersEqual("0612345678", null))
        assertFalse(areNumbersEqual(null, null))
    }

    @Test
    fun theMatchKeyIsTheLastFourDigits() {
        assertEquals("5678", numberMatchKey("06 12 34 56 78"))
        assertEquals("5678", numberMatchKey("+33612345678"))
        assertEquals("3179", numberMatchKey("3179"))
        assertEquals("", numberMatchKey("112"))
        assertEquals("", numberMatchKey(""))
    }

    @Test
    fun theMatchKeyLeavesTheExtensionOut() {
        assertEquals("5678", numberMatchKey("0612345678,4321"))
        assertEquals("5678", numberMatchKey("0612345678;4321"))
        assertEquals("", numberMatchKey(",1234"))
    }

    @Test
    fun numbersThatMatchAlwaysShareTheirKey() {
        val written = listOf("0612345678", "+33612345678", "0033612345678", "06.12.34.56.78", "0612345678,99")
        for (a in written) for (b in written) {
            if (areNumbersEqual(a, b)) assertEquals("$a / $b", numberMatchKey(a), numberMatchKey(b))
        }
    }

    @Test
    fun duplicatesOfANumberFoldIntoItsInternationalForm() {
        assertEquals(listOf("+33612345678"), deduplicateNumbers(listOf("0612345678", "+33612345678")))
        assertEquals(listOf("+33612345678"), deduplicateNumbers(listOf("+33612345678", "0612345678")))
    }

    @Test
    fun ofTwoWritingsOfTheSameFormTheLongerStays() {
        assertEquals(listOf("06 12 34 56 78"), deduplicateNumbers(listOf("0612345678", "06 12 34 56 78")))
        assertEquals(listOf("06 12 34 56 78"), deduplicateNumbers(listOf("06 12 34 56 78", "0612345678")))
        assertEquals(listOf("+33 6 12 34 56 78"), deduplicateNumbers(listOf("+33612345678", "+33 6 12 34 56 78")))
        assertEquals(listOf("+33612345678"), deduplicateNumbers(listOf("+33612345678", "06 12 34 56 78")))
        assertEquals("of the same length, the first", listOf("06-12-34-56-78"), deduplicateNumbers(listOf("06-12-34-56-78", "06 12 34 56 78")))
    }

    @Test
    fun aDuplicateIsFoldedWhereItsNumberFirstStood() {
        assertEquals(listOf("0476000001", "+33612345678", "3179"), deduplicateNumbers(listOf("0476000001", "0612345678", "+33612345678", "3179")))
    }

    @Test
    fun differentNumbersAllStayInTheirOrder() {
        val numbers = listOf("0612345678", "0476000001", "3179")
        assertEquals(numbers, deduplicateNumbers(numbers))
        assertEquals(emptyList<String>(), deduplicateNumbers(emptyList()))
    }

    @Test
    fun aContactsDefaultNumberCountsWhileTheContactHasIt() {
        val prefs = PreferenceManager(app)
        val contact = Contact(id = "7", name = "Alice", phoneNumbers = listOf("0612345678", "0476000001"))
        assertNull(prefs.favoriteNumberOf(contact))

        prefs.setFavoriteNumber("7", "+33476000001")
        assertEquals("+33476000001", prefs.favoriteNumberOf(contact))
        assertNull(prefs.favoriteNumberOf(contact.copy(phoneNumbers = listOf("0612345678"))))
        assertNull(prefs.favoriteNumberOf(contact.copy(id = "8")))
    }

    @Test
    fun whatOnlyHelpsReadingIsLeftOut() {
        val written = listOf("06.12-34 56/78" to "0612345678", "(202) 555-0143" to "2025550143", "04 76 00 00 01,,12;3" to "0476000001,,12;3", "*#06#" to "*#06#", "+33 (0)6 12 34 56 78" to "+33612345678")
        for ((number, bare) in written) assertEquals(bare, withoutSeparators(number))
        assertEquals("whether an Italian zero goes is not known", "+39 (0)6 1234567", withoutSeparators("+39 (0)6 1234567"))
    }
}

package auk.dialer.vroot.controller.util

import auk.dialer.vroot.controller.util.EventDates.Day
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class EventDatesTest {
    private val march12 = Day(1990, 3, 12)

    @Test
    fun aDateIsReadInEveryFormAppsWrite() {
        for (raw in listOf(
            "1990-03-12", "1990/03/12", "1990.3.12", "19900312", "12/03/1990", "12.03.1990", "12-3-1990",
            " 1990-03-12 ", "1990-03-12T00:00:00Z", "1990-03-12 00:00"
        )) assertEquals(raw, march12, EventDates.parse(raw))
    }

    @Test
    fun aDateWithoutItsYearIsReadToo() {
        for (raw in listOf("--03-12", "--0312", "12/03", "12.3")) assertEquals(raw, Day(null, 3, 12), EventDates.parse(raw))
    }

    @Test
    fun theOrderOfDayAndMonthIsThatOfTheLanguage() {
        assertEquals(Day(1990, 4, 3), EventDates.parse("03/04/1990", Locale.FRANCE))
        assertEquals(Day(1990, 3, 4), EventDates.parse("03/04/1990", Locale.US))
    }

    @Test
    fun aNumberPastTwelveIsTheDayWhateverTheLanguage() {
        assertEquals(march12.copy(day = 13), EventDates.parse("13/03/1990", Locale.US))
        assertEquals(march12.copy(day = 13), EventDates.parse("03/13/1990", Locale.FRANCE))
        assertEquals("twelve can be a month", Day(1990, 12, 3), EventDates.parse("12/03/1990", Locale.US))
        assertEquals("twelve can be a month", Day(1990, 12, 3), EventDates.parse("03/12/1990", Locale.FRANCE))
    }

    @Test
    fun whatIsNoDateIsRefused() {
        for (raw in listOf("", "bientôt", "1990-13-01", "1990-02-30", "31/04/1990", "1990-00-10", "1990-01-00", "13/13/1990", "1990", "90-03-12", "--13-01")) {
            assertNull(raw, EventDates.parse(raw))
        }
    }

    @Test
    fun february29thNeedsALeapYearOrNone() {
        assertEquals(Day(null, 2, 29), EventDates.parse("--02-29"))
        assertEquals(Day(2000, 2, 29), EventDates.parse("2000-02-29"))
        assertNull(EventDates.parse("1990-02-29"))
    }

    @Test
    fun aDateIsStoredInTheStandardForm() {
        assertEquals("1990-03-12", EventDates.store(march12))
        assertEquals("--03-12", EventDates.store(march12.copy(year = null)))
        assertEquals("0987-01-02", EventDates.store(Day(987, 1, 2)))
        assertEquals(march12, EventDates.parse(EventDates.store(march12)))
    }

    @Test
    @Config(qualifiers = "ar-rEG")
    fun theStandardFormKeepsPlainDigitsInEveryLanguage() {
        assertEquals("1990-03-12", EventDates.store(march12))
        assertEquals("--03-12", EventDates.store(march12.copy(year = null)))
    }

    @Test
    fun aDateShowsTheWayTheLanguageWritesIt() {
        assertEquals("12 mars 1990", EventDates.format("19900312"))
        assertEquals("March 12, 1990", EventDates.format("1990-03-12", Locale.US))
        assertEquals("12 mars", EventDates.format("--03-12"))
        assertEquals("29 février", EventDates.format("--02-29"))
        assertEquals("bientôt", EventDates.format("bientôt"))
    }

    @Test
    fun theAgeTurnsOnTheBirthday() {
        assertEquals(35, EventDates.age(march12, LocalDate.of(2026, 3, 11)))
        assertEquals(36, EventDates.age(march12, LocalDate.of(2026, 3, 12)))
        assertEquals(36, EventDates.age(march12, LocalDate.of(2026, 4, 1)))
        assertEquals(35, EventDates.age(march12, LocalDate.of(2026, 2, 28)))
        assertEquals(0, EventDates.age(march12, LocalDate.of(1990, 3, 12)))
    }

    @Test
    fun noAgeWithoutAYearNorBeforeBirth() {
        assertNull(EventDates.age(march12.copy(year = null), LocalDate.of(2026, 1, 1)))
        assertNull(EventDates.age(march12, LocalDate.of(1990, 3, 11)))
    }

    @Test
    fun twoWritingsOfOneDayAreTheSame() {
        assertTrue(EventDates.sameDay("1990-03-12", "19900312"))
        assertTrue(EventDates.sameDay("bientôt ", "bientôt"))
        assertFalse(EventDates.sameDay("1990-03-12", "--03-12"))
        assertFalse(EventDates.sameDay("1990-03-12", "bientôt"))
        assertFalse(EventDates.sameDay("bientôt", "1990-03-12"))
        assertFalse(EventDates.sameDay("bientôt", "demain"))
    }
}

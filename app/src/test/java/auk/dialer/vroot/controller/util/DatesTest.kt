package auk.dialer.vroot.controller.util

import android.provider.Settings
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.setAndroidClockToNow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class DatesTest {
    private val machineZone = TimeZone.getDefault()
    private val today get() = LocalDate.now()

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        setAndroidClockToNow()
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
    }

    @After
    fun tearDown() = TimeZone.setDefault(machineZone)

    private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun LocalDate.at(hour: Int, minute: Int = 0) = LocalDateTime.of(this, LocalTime.of(hour, minute)).millis()

    @Test
    fun todayAndYesterdayGoByTheirName() {
        assertEquals("Aujourd’hui", formatDateHeader(app, today.at(0)).replace('\'', '’'))
        assertEquals("Aujourd’hui", formatDateHeader(app, today.at(23, 59)).replace('\'', '’'))
        assertEquals("Hier", formatDateHeader(app, today.minusDays(1).at(0)))
        assertEquals("Hier", formatDateHeader(app, today.minusDays(1).at(23, 59)))
    }

    @Test
    fun anOlderDayIsWrittenInTheOrderOfTheLanguage() {
        assertEquals("14 novembre 2023", formatDateHeader(app, LocalDate.of(2023, 11, 14).at(12)))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun inEnglishTheMonthComesFirst() {
        assertEquals("November 14, 2023", formatDateHeader(app, LocalDate.of(2023, 11, 14).at(12)))
        assertEquals("Yesterday", formatDateHeader(app, today.minusDays(1).at(12)))
    }

    @Test
    fun theYearShowsOnlyWhenItIsNotThisOne() {
        // Two days neither of which is today or yesterday, whatever the day the test runs.
        val thisYear = if (today.dayOfYear > 40) LocalDate.of(today.year, 1, 15) else LocalDate.of(today.year, 12, 15)
        val written = formatDateHeader(app, thisYear.at(12))
        assertEquals(if (thisYear.monthValue == 1) "15 janvier" else "15 décembre", written)
        assertEquals("$written ${today.year - 1}", formatDateHeader(app, thisYear.withYear(today.year - 1).at(12)))
    }

    @Test
    fun aDateCarriesItsTime() {
        assertEquals("Hier, 09:05", formatDate(app, today.minusDays(1).at(9, 5)))
        assertEquals("14 novembre 2023, 18:30", formatDate(app, LocalDate.of(2023, 11, 14).at(18, 30)))
        assertEquals("18:30", formatTime(app, LocalDate.of(2023, 11, 14).at(18, 30)))
    }

    @Test
    fun theTimeFollowsThe12Or24HourSettingAsItChanges() {
        val evening = LocalDate.of(2023, 11, 14).at(18, 30)
        assertEquals("18:30", formatTime(app, evening))
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "12")
        assertEquals("6:30 PM", formatTime(app, evening).replace(Regex("\\p{Z}"), " "))
    }

    @Test
    fun theTimeFollowsTheTimeZoneAsItChanges() {
        val evening = LocalDate.of(2023, 11, 14).at(18, 30)
        assertEquals("18:30", formatTime(app, evening))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertEquals("02:30", formatTime(app, evening))
    }

    @Test
    fun aDurationReadsAsAClock() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("01:15", formatDuration(75))
        assertEquals("1:01:15", formatDuration(3675))
    }

    @Test
    fun callsAreFiledUnderTheirDayInTheirOrder() {
        val calls = listOf(
            today.at(10), today.at(1), today.minusDays(1).at(23, 59), today.minusDays(1).at(0),
            LocalDate.of(2023, 11, 14).at(12), LocalDate.of(2022, 11, 14).at(12)
        )
        val grouped = calls.groupedByDay(app) { it }
        assertEquals(
            listOf("Aujourd’hui", "Hier", "14 novembre 2023", "14 novembre 2022"),
            grouped.keys.map { it.replace('\'', '’') }
        )
        assertEquals(listOf(calls.subList(0, 2), calls.subList(2, 4), calls.subList(4, 5), calls.subList(5, 6)), grouped.values.toList())
        assertEquals(emptyMap<String, List<Long>>(), emptyList<Long>().groupedByDay(app) { it })
    }

    @Test
    fun aDayEndsAtLocalMidnightEvenWhenTheClocksChange() {
        // 31 March 2024, summer time: 23:30 UTC the day before is already the 31st in Paris.
        val calls = listOf(LocalDate.of(2024, 3, 31).at(23, 30), LocalDate.of(2024, 3, 31).at(0, 30), LocalDate.of(2024, 3, 30).at(23, 30))
        val grouped = calls.groupedByDay(app) { it }
        assertEquals(listOf("31 mars 2024", "30 mars 2024"), grouped.keys.toList())
        assertEquals(calls.take(2), grouped["31 mars 2024"])
    }
}

package auk.dialer.vroot.view.screen

import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** The sheet a sort is picked in, wherever it comes from and whatever it is made of. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class SortSheetsTest(private val fromBottom: Boolean, private val glass: Boolean) {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()
    private val height get() = app.resources.displayMetrics.heightPixels
    private val people = listOf("Alice Zola", "Bob Durand")

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        auk.get<PreferenceManager>().run {
            setInt(PreferenceManager.KEY_SORT_SHEET_POSITION, if (fromBottom) PreferenceManager.SHEET_POSITION_BOTTOM else PreferenceManager.SHEET_POSITION_TOP)
            setGlassEffect(glass)
        }
    }

    private fun assertOnItsSide(title: Int) {
        val place = screen.placeOf(title).y
        assertTrue("$place of $height", if (fromBottom) place > height * 0.3f else place < height * 0.2f)
    }

    @Test
    fun contactsAreSortedAndItLeavesOnABackOrATouchBeside() {
        auk.save(people[0], "0612345678")
        auk.save(people[1], "0476000001")
        screen.open()
        screen.tap(R.string.nav_contacts)
        screen.waitUntil("them") { people.all(screen::sees) }
        screen.tap(R.string.content_desc_show_filters)
        fun listed() = people.sortedBy { screen.placeOf(it).y }
        assertEquals(people, listed())
        screen.tap(R.string.contact_sort_first_name)
        assertOnItsSide(R.string.contact_sort_title)
        assertTrue(screen.isOn(R.string.contact_sort_first_name))
        screen.tap(R.string.contact_sort_last_name)
        assertTrue("open for the order of the names too", screen.sees(R.string.contact_sort_title) && screen.isOn(R.string.contact_sort_last_name))
        screen.back()
        assertFalse(screen.sees(R.string.contact_sort_title))
        assertEquals(people.reversed(), listed())

        screen.tap(R.string.contact_sort_last_name)
        val beside = screen.placeOf(R.string.contact_sort_title).run { copy(y = if (fromBottom) height * 0.1f else height * 0.95f) }
        screen.touchAt(beside)
        assertFalse(screen.sees(R.string.contact_sort_title))
    }

    @Test
    fun callsAreSortedAndItLeavesByItself() {
        logCall("0476000001", System.currentTimeMillis())
        logCall("0476000002", System.currentTimeMillis() - 1000)
        screen.open()
        screen.waitUntil("them") { screen.sees("04 76 00 00 02") }
        screen.tap(R.string.content_desc_show_filters)
        fun first() = screen.texts().first { it.startsWith("04 76") }
        assertEquals("04 76 00 00 01", first())
        screen.tap(R.string.call_sort_newest)
        screen.tap(R.string.call_sort_oldest)
        assertFalse(screen.sees(R.string.call_sort_most_called))
        assertEquals("04 76 00 00 02", first())
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "fromBottom {0} glass {1}")
        fun sheets() = listOf(true, false).flatMap { side -> listOf(true, false).map { arrayOf(side, it) } }
    }
}

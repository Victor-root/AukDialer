package auk.dialer.vroot.view.screen

import android.graphics.Insets
import android.telecom.Call
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.components.AukSelectionActionBar
import auk.dialer.vroot.view.components.BottomBarContent
import auk.dialer.vroot.view.screen.onboarding.RecentsPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class NavigationBarsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()
    private val prefs get() = auk.get<PreferenceManager>()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
    }

    @Test
    fun colouredGlassIsWrittenOnInWhatReads() {
        prefs.setGlassEffect(true)
        prefs.setBoolean(PreferenceManager.KEY_SHOW_HEADER_FILTERS, true)
        for (night in listOf("+notnight", "+night")) {
            RuntimeEnvironment.setQualifiers(night)
            for (split in listOf(false, true)) for (accent in 0..PreferenceManager.BAR_ACCENT_MAX) {
                prefs.setInt(PreferenceManager.KEY_BAR_ACCENT, accent)
                prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, split)
                prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, if (split) PreferenceManager.TOP_BAR_FLOATING else PreferenceManager.TOP_BAR_ATTACHED)
                screen.open()
                assertEquals("$night, split $split, $accent", emptyList<String>(), screen.faintTexts().filterNot { "\"DEBUG\"" in it })
            }
        }
    }

    @Test
    fun glassLeavesTheAttachedBarsWhereTheyAre() {
        fun places(header: Int, split: Boolean, glass: Boolean): List<Offset> {
            prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, header)
            prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, split)
            prefs.setGlassEffect(glass)
            screen.open()
            return listOf(R.string.settings_title, R.string.nav_contacts, R.string.nav_recordings).map(screen::placeOf)
        }
        val attached = places(PreferenceManager.TOP_BAR_ATTACHED, split = false, glass = false)
        assertEquals(attached, places(PreferenceManager.TOP_BAR_ATTACHED, split = false, glass = true))
        val floating = places(PreferenceManager.TOP_BAR_FLOATING, split = true, glass = true)
        assertTrue("$attached $floating", attached.zip(floating).none { (one, other) -> one == other })
    }

    @Test
    @Config(sdk = [29, 30])
    fun swipingAndReopeningRevealTheSelectedTabWithoutGlassSupport() {
        prefs.setBoolean(PreferenceManager.KEY_GLASS_EFFECT, true)
        prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, true)
        prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, PreferenceManager.TOP_BAR_FLOATING)
        assertFalse(prefs.hasGlassEffect())
        screen.open()
        val button = screen.placeOf(R.string.content_desc_dialpad)
        fun checkBar(label: Int) {
            assertTrue(screen.placesOf(app.getString(label)).any { it.y > button.y - 64f })
            assertTrue(screen.isOn(label))
            assertEquals(button, screen.placeOf(R.string.content_desc_dialpad))
        }
        for (label in listOf(R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail, R.string.nav_recordings)) {
            screen.slide(Offset(650f, 900f), Offset(150f, 900f))
            checkBar(label)
        }
        screen.rebuild()
        checkBar(R.string.nav_recordings)
    }

    @Test
    fun theWelcomeSampleIncludesTheAttachedDialpadAndEnabledFilters() {
        prefs.setShowHeaderFilters(true)
        screen.show { RecentsPreview() }
        assertTrue(screen.sees(R.string.content_desc_dialpad))
        assertTrue(screen.sees(R.string.call_sort_newest))
    }

    @Test
    fun theRecentsSampleUsesTheChosenSplitBar() {
        prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, true)
        screen.show { RecentsPreview() }
        assertTrue(screen.sees(R.string.content_desc_dialpad))
        assertTrue(screen.placeOf(R.string.content_desc_dialpad).x > screen.placeOf(R.string.nav_contacts).x)
    }

    @Test
    fun browsingTabsLeavesThePageAndTheDialpadAlone() {
        val page = mutableIntStateOf(0)
        val tabs = listOf(0, 2, 1, 4, 3)
        screen.show {
            Box(Modifier.width(300.dp)) {
                BottomBarContent(tabs, page.intValue, null, true, {}) { page.intValue = it.value }
            }
        }
        val dialpad = screen.placeOf(R.string.content_desc_dialpad)
        assertFalse(screen.sees(R.string.nav_voicemail))
        repeat(tabs.size) {
            if (!screen.sees(R.string.nav_voicemail)) screen.slide(Offset(420f, dialpad.y), Offset(45f, dialpad.y))
        }
        assertTrue(screen.sees(R.string.nav_voicemail))
        assertFalse(screen.sees(R.string.nav_recents))
        assertEquals(0, page.intValue)
        assertEquals(dialpad, screen.placeOf(R.string.content_desc_dialpad))
        screen.tap(R.string.nav_voicemail)
        assertEquals(4, page.intValue)
        page.intValue = 0
        screen.settle()
        assertTrue(screen.sees(R.string.nav_recents))
        page.intValue = 4
        screen.settle()
        assertTrue(screen.sees(R.string.nav_voicemail))
        assertEquals(dialpad, screen.placeOf(R.string.content_desc_dialpad))
    }

    @Test
    fun theActionsFadeWhereMoreAreToCome() {
        screen.show {
            Box(Modifier.width(320.dp)) {
                AukSelectionActionBar(1, {}) { repeat(6) { Box(Modifier.size(48.dp).background(Color.Red)) } }
            }
        }
        val line = screen.placeOf(R.string.action_clear_selection).y
        // At xhdpi, the row's end kept clear.
        val end = 2 * (320 - 4)
        fun red(x: Int) = screen.picture().getPixel(x, line.toInt()) == Color.Red.toArgb()
        assertTrue("whole inside", red(end - 80))
        assertFalse("faded where it is cut", red(end - 6))
        screen.slide(Offset(end - 40f, line), Offset(200f, line))
        assertTrue("nothing more after the last one", red(end - 6))
    }

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h791dp-xhdpi")
    fun theTabsAreEvenlySpacedWhateverTheirNames() {
        for (tabs in listOf(listOf(0, 2, 4, 3), listOf(0, 2, 1, 4, 3))) {
            screen.show { BottomBarContent(tabs, 0, null, true, {}) {} }
            val names = tabs.map { listOf(R.string.nav_recents, R.string.nav_favorites, R.string.nav_contacts, R.string.nav_voicemail, R.string.nav_recordings)[it] }
            // The last of five shows in part, its middle out of sight.
            val steps = names.take(4).map { screen.placeOf(it).x }.zipWithNext { a, b -> b - a }
            assertTrue("$steps", steps.max() - steps.min() < 2f)
        }
    }

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h791dp-xhdpi")
    fun theBarOfTheMainScreenScrollsToItsLastTab() {
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = true)
        val dialpad = screen.placeOf(R.string.content_desc_dialpad)
        val before = screen.placesOf(app.getString(R.string.nav_contacts)).last()
        repeat(3) { screen.slide(Offset(480f, dialpad.y), Offset(100f, dialpad.y)) }
        // Five tabs of 56 dp in 256.
        assertEquals("all the way", before.x - 2 * 24, screen.placesOf(app.getString(R.string.nav_contacts)).last().x, 2f)
        screen.tap(R.string.nav_recordings)
        assertTrue(screen.isOn(R.string.nav_recordings))
    }

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h791dp-xhdpi")
    fun aBarStartsToScrollOnceATabIsAdded() {
        prefs.setHiddenBottomNavTabs(setOf(PreferenceManager.TAB_FAVORITES))
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = true)
        val dialpad = screen.placeOf(R.string.content_desc_dialpad)
        fun contacts() = screen.placesOf(app.getString(R.string.nav_contacts)).last().x
        prefs.setHiddenBottomNavTabs(emptySet())
        screen.settle()
        val before = contacts()
        fun checkBothEnds(moment: String) {
            repeat(2) { screen.slide(Offset(480f, dialpad.y), Offset(100f, dialpad.y)) }
            assertEquals("$moment, all the way", before - 2 * 24, contacts(), 2f)
            repeat(2) { screen.slide(Offset(100f, dialpad.y), Offset(480f, dialpad.y)) }
            assertEquals("$moment, and back", before, contacts(), 2f)
        }
        checkBothEnds("once added")
        screen.hold("Alice Durand")
        screen.tap(R.string.action_clear_selection)
        checkBothEnds("after a selection")
        screen.tap(R.string.content_desc_dialpad)
        screen.back()
        checkBothEnds("back from the dialpad")
        prefs.setHiddenBottomNavTabs(setOf(PreferenceManager.TAB_FAVORITES))
        screen.settle()
        prefs.setHiddenBottomNavTabs(emptySet())
        screen.settle()
        checkBothEnds("once taken off and added again")
    }

    @Test
    fun theButtonsOfAPageStandInLineOverTheDialpad() {
        for (n in 10..35) logCall("04760000$n", System.currentTimeMillis() - n * 60_000L)
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = true)
        val dialpad = screen.placeOf(R.string.content_desc_dialpad)
        screen.slide(Offset(400f, 1200f), Offset(400f, 500f))
        val up = screen.placeOf(R.string.content_desc_scroll_to_top)
        assertEquals("one over the other", dialpad.x, up.x, 1f)
        // Half of each and the gap that parts them on the other bar.
        assertEquals(2f * (28 + 8 + 20), dialpad.y - up.y, 2f)
        screen.tap(R.string.nav_contacts)
        assertEquals(dialpad.x, screen.placeOf(R.string.action_add_contact).x, 1f)
    }

    @Test
    fun theButtonsOfAPageStayAboveACallUnderWay() {
        val call = auk.phone.talksTo("0476000001")
        for (n in 10..35) logCall("04760000$n", System.currentTimeMillis() - n * 60_000L)
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = true)
        screen.slide(Offset(400f, 1200f), Offset(400f, 500f))
        val banner = screen.placeOf(R.string.notif_active_call)
        assertTrue(screen.placeOf(R.string.content_desc_scroll_to_top).y + 2 * 20 < banner.y)
        auk.phone.move(call, Call.STATE_DISCONNECTED)
        screen.settle()
        assertTrue("back over the dialpad", screen.placeOf(R.string.content_desc_scroll_to_top).y > banner.y - 2 * 20)
    }

    @Test
    fun iconsFitWithoutTheHiddenRecentsButton() {
        prefs.setBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, true)
        screen.show {
            Box(Modifier.width(264.dp)) {
                BottomBarContent(listOf(4, 2, 1, 3), 2, null, true, {}) {}
            }
        }
        assertFalse(screen.sees(R.string.content_desc_dialpad))
        val icons = listOf(R.string.nav_recordings, R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail)
        val positions = icons.map { screen.placeOf(it).x }
        assertTrue(positions.zipWithNext().all { (left, right) -> left < right })
        screen.slide(Offset(460f, 60f), Offset(50f, 60f))
        assertEquals(positions, icons.map { screen.placeOf(it).x })
    }

    @Test
    fun aRestoredRightToLeftBarShowsTheLastPageBesideTheFixedButton() {
        prefs.setBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, true)
        val width = mutableIntStateOf(411)
        screen.show {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.width(width.intValue.dp)) {
                    BottomBarContent(listOf(0, 2, 1, 4, 3), 4, null, true, {}) {}
                }
            }
        }
        width.intValue = 280
        screen.settle()
        assertTrue(screen.sees(R.string.nav_voicemail))
        assertFalse(screen.sees(R.string.nav_recents))
        val last = screen.placeOf(R.string.nav_voicemail)
        val previous = screen.placeOf(R.string.nav_recordings)
        assertTrue(last.x < previous.x)
        assertTrue(previous.x < screen.placeOf(R.string.content_desc_dialpad).x)
    }

    private fun setHeader(style: Int, glass: Boolean, accent: Int = PreferenceManager.BAR_ACCENT_MAX) {
        prefs.setGlassEffect(glass)
        prefs.setInt(PreferenceManager.KEY_BAR_ACCENT, accent)
        prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, style)
    }

    private fun openBars(style: Int, glass: Boolean, edge: Boolean, split: Boolean = true) {
        setHeader(style, glass)
        prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, split)
        prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, edge)
        screen.bars = Insets.of(0, 60, 0, 96)
        auk.save("Alice Durand", "0612345678")
        logCall("0612345678", System.currentTimeMillis())
        screen.open()
        screen.waitUntil("the call") { screen.sees("Alice Durand") }
    }

    @Test
    fun callsPassBehindTheSolidBarButTheLastOneStopsAboveIt() {
        for (n in 10..35) {
            auk.save("Personne $n", "04760000$n")
            logCall("04760000$n", System.currentTimeMillis() - n * 60_000L)
        }
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = true)
        val button = screen.placeOf(R.string.content_desc_dialpad)
        val topOfBar = button.y - 64f
        var behind = false
        screen.eachScreenful {
            assertTrue(screen.underBars().isEmpty())
            behind = behind || screen.texts().filter { it.startsWith("Personne ") }
                .any { name -> screen.placesOf(name).any { it.y > topOfBar } }
        }
        assertTrue(behind)
        assertTrue(screen.sees("Personne 35"))
        assertTrue(screen.placeOf("Personne 35").y < topOfBar)
    }

    @Test
    fun aFloatingHeaderKeepsTheListStillWithAnAttachedBottomBar() {
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = false, split = false)
        val first = screen.placeOf("Alice Durand")
        val tab = screen.placeOf(R.string.nav_contacts)
        screen.hold("Alice Durand")
        assertTrue(screen.placeOf(R.string.action_clear_selection).y < first.y)
        assertEquals(first.y, screen.placeOf("Alice Durand").y, 1f)
        assertEquals(tab, screen.placeOf(R.string.nav_contacts))
        screen.back()
        assertEquals(first.y, screen.placeOf("Alice Durand").y, 1f)
    }

    /** The rows picked are dealt with from the header, whatever the bars look like. */
    private fun checkSelection() {
        val header = screen.placeOf(R.string.settings_title)
        val dialpad = screen.placeOf(R.string.content_desc_dialpad)
        val first = screen.placeOf("Alice Durand")
        screen.hold("Alice Durand")
        assertFalse(screen.sees(R.string.settings_title))
        assertEquals("in its place", header.y, screen.placeOf(R.string.action_clear_selection).y, 1f)
        assertEquals(first.y, screen.placeOf("Alice Durand").y, 1f)
        assertEquals("the bar is left alone", dialpad, screen.placeOf(R.string.content_desc_dialpad))
        assertTrue(screen.sees(R.string.nav_contacts))
        screen.tap(R.string.action_clear_selection)
        assertEquals(header, screen.placeOf(R.string.settings_title))
        assertEquals(first.y, screen.placeOf("Alice Durand").y, 1f)
    }

    @Test
    fun aHeaderScrolledAwayComesBackForASelectionAndLeavesTheListAlone() {
        for (n in 10..45) logCall("04760000$n", System.currentTimeMillis() - n * 60_000L)
        prefs.setBoolean(PreferenceManager.KEY_HIDE_HEADER_ON_SCROLL, true)
        prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, true)
        for (style in listOf(PreferenceManager.TOP_BAR_ATTACHED, PreferenceManager.TOP_BAR_FLOATING, PreferenceManager.TOP_BAR_MINIMAL)) {
            for (glass in listOf(false, true)) for (edge in listOf(false, true)) {
                val look = "style $style, glass $glass, edge $edge"
                setHeader(style, glass)
                prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, edge)
                screen.bars = Insets.of(0, 60, 0, 96)
                screen.open()
                screen.waitUntil("the calls") { screen.sees("04 76 00 00 10") }
                screen.slide(Offset(400f, 1200f), Offset(400f, 400f))
                // What is left of it lies under the status bar's band.
                fun away() = !screen.sees(R.string.settings_title) || screen.placeOf(R.string.settings_title).y < 60
                assertTrue(look, away())
                val row = screen.texts().filter { it.startsWith("04 76") }.let { it[it.size / 2] }
                val before = screen.placeOf(row)
                screen.hold(row)
                assertEquals("$look, the list stays", before.y, screen.placeOf(row).y, 1f)
                assertTrue("$look, clear of the status bar", screen.placeOf(R.string.action_clear_selection).y > 60 + 24)
                screen.tap(R.string.action_clear_selection)
                assertFalse("$look, the button answers", screen.sees(R.string.action_clear_selection))
                assertTrue("$look, away again", away())
                assertEquals("$look, the list stays after it", before.y, screen.placeOf(row).y, 1f)
            }
        }
    }

    @Test
    fun theDialpadOpensDuringASelectionWhichIsThereAfterIt() {
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = true)
        screen.hold("Alice Durand")
        screen.tap(R.string.content_desc_dialpad)
        assertTrue(screen.sees(R.string.dialpad_title))
        screen.back()
        assertTrue(screen.sees(R.string.action_clear_selection))
    }

    @Test
    fun theFilterPickedIsWrittenOnEveryHeader() {
        prefs.setShowHeaderFilters(true)
        for (style in listOf(PreferenceManager.TOP_BAR_ATTACHED, PreferenceManager.TOP_BAR_FLOATING, PreferenceManager.TOP_BAR_MINIMAL)) {
            for (accent in listOf(0, PreferenceManager.BAR_ACCENT_MAX)) for (glass in listOf(false, true)) {
                setHeader(style, glass, accent)
                screen.open()
                val chip = screen.lookOf(screen.placeOf(R.string.filter_all), 40, 24)
                val looks = (0 until chip.width).flatMap { x -> (0 until chip.height).map { y -> ColorUtils.calculateLuminance(chip.getPixel(x, y)) } }
                val contrast = (looks.max() + 0.05) / (looks.min() + 0.05)
                assertTrue("style $style, accent $accent, glass $glass: $contrast", contrast > 3)
            }
        }
    }

    @Test
    fun solidBarsStayInPlaceWhenPickingCalls() {
        openBars(PreferenceManager.TOP_BAR_FLOATING, glass = false, edge = true)
        val image = screen.picture()
        assertEquals(image.getPixel(1, image.height / 2), image.getPixel(1, 30))
        checkSelection()
    }

    @Test
    fun minimalUsesThePageColourEvenWithGlassAndBands() {
        openBars(PreferenceManager.TOP_BAR_MINIMAL, glass = true, edge = false)
        val image = screen.picture()
        assertEquals(image.getPixel(1, image.height / 2), image.getPixel(1, 30))
        checkSelection()
    }
}

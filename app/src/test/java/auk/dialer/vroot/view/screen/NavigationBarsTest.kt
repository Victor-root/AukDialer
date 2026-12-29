package auk.dialer.vroot.view.screen

import android.graphics.Insets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
    fun aHiddenSelectionActionHasAnEdgeCueUntilScrolledIntoView() {
        screen.show {
            Box(Modifier.width(320.dp)) {
                BottomBarContent(listOf(0, 2), 0, null, true, {}, selection = {
                    AukSelectionActionBar(1, {}) {
                        // Blank targets isolate the cue from the artwork on the buttons.
                        repeat(5) { Box(Modifier.size(48.dp)) }
                    }
                }) {}
            }
        }
        val clear = screen.placeOf(R.string.action_clear_selection)
        fun hasCue(): Boolean {
            val edge = screen.lookOf(Offset(clear.x - 88f, clear.y), 16, 32)
            return (0 until edge.width).any { x ->
                (0 until edge.height).any { y -> edge.getPixel(x, y) != edge.getPixel(0, 0) }
            }
        }
        assertTrue(hasCue())
        screen.slide(Offset(clear.x - 130f, clear.y), Offset(110f, clear.y))
        assertFalse(hasCue())
        assertEquals(clear, screen.placeOf(R.string.action_clear_selection))
    }

    @Test
    fun fullWidthTabsFadeOnlyAtTheEdgeWithMoreContent() {
        prefs.setBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, true)
        val page = mutableIntStateOf(0)
        val width = mutableIntStateOf(160)
        screen.show {
            Box(Modifier.width(width.intValue.dp)) {
                BottomBarContent(listOf(0, 2), page.intValue, null, true, {}) {}
            }
        }
        // At xhdpi the panel has an 8 dp gutter on each side of the viewport.
        fun checkEdges() {
            val button = screen.placeOf(R.string.content_desc_dialpad)
            val image = screen.picture()
            fun faded(edge: Int, direction: Int): Boolean {
                val y = button.y.toInt() - 16
                return (1..11).map { image.getPixel(edge + direction * it, y) }.distinct().size > 3
            }
            assertEquals(page.intValue == 1, faded(40, -1))
            assertEquals(page.intValue == 0, faded(button.x.toInt() - 88, 1))
        }
        // The viewport is exactly one 56 dp target, then slightly narrower.
        for (dp in listOf(160, 158)) {
            width.intValue = dp
            for (index in 0..1) {
                page.intValue = index
                screen.settle()
                checkEdges()
            }
        }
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

    private fun openBars(style: Int, glass: Boolean, edge: Boolean, split: Boolean = true) {
        prefs.setGlassEffect(glass)
        prefs.setInt(PreferenceManager.KEY_BAR_ACCENT, PreferenceManager.BAR_ACCENT_MAX)
        prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, style)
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

    private fun checkSelection() {
        val header = screen.placeOf(R.string.settings_title)
        val button = screen.placeOf(R.string.content_desc_dialpad)
        val first = screen.placeOf("Alice Durand")
        screen.hold("Alice Durand")
        assertEquals(header, screen.placeOf(R.string.settings_title))
        assertEquals(first.y, screen.placeOf("Alice Durand").y, 1f)
        assertFalse(screen.sees(R.string.content_desc_dialpad))
        assertEquals(button, screen.placeOf(R.string.action_clear_selection))
        assertTrue(screen.isEnabled(app.getString(R.string.action_clear_selection)))
        screen.tap(R.string.action_clear_selection)
        assertEquals(button, screen.placeOf(R.string.content_desc_dialpad))
        assertEquals(first.y, screen.placeOf("Alice Durand").y, 1f)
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

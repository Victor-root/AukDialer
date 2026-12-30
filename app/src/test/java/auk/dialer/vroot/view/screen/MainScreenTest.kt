package auk.dialer.vroot.view.screen

import android.Manifest
import android.graphics.Insets
import android.telecom.Call
import androidx.compose.ui.geometry.Offset
import androidx.core.view.WindowCompat
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the tabs share: their header, its search, the bar or the menu that leads to them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class MainScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val tabs = listOf(R.string.nav_recents, R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail, R.string.nav_recordings)
    private val middle = Offset(400f, 900f)

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        prefs = auk.get()
    }

    private fun name(label: Int) = app.getString(label)
    /** The tab the header names: its name is first there, then on the bar. */
    private fun shownTab(): Int = tabs.single { screen.texts().indexOf(name(it)) in 0..1 }
    private fun swipe(toLeft: Boolean) = screen.slide(middle + Offset(if (toLeft) 250f else -250f, 0f), middle + Offset(if (toLeft) -250f else 250f, 0f))

    // The tabs

    @Test
    fun theBarLeadsToEachTab() {
        screen.open()
        assertEquals(R.string.nav_recents, shownTab())
        for (tab in tabs.drop(1) + tabs.first()) {
            screen.tap(tab)
            assertEquals(name(tab), name(shownTab()))
            assertTrue(screen.isOn(tab))
            assertEquals("one at a time", 1, tabs.count(screen::isOn))
        }
    }

    @Test
    fun aSwipeLeadsToTheNextOne() {
        screen.open()
        swipe(toLeft = true)
        assertEquals(R.string.nav_contacts, shownTab())
        assertTrue(screen.isOn(R.string.nav_contacts))
        swipe(toLeft = true)
        assertEquals(R.string.nav_favorites, shownTab())
        swipe(toLeft = false)
        assertEquals(R.string.nav_contacts, shownTab())
    }

    @Test
    fun theFirstTabHasNothingBeforeIt() {
        screen.open()
        swipe(toLeft = false)
        assertEquals(R.string.nav_recents, shownTab())
        assertFalse(screen.sees(R.string.drawer_subtitle))
    }

    @Test
    fun theTabStaysWhereverItGoesOnTheBar() {
        screen.open()
        screen.tap(R.string.nav_favorites)
        prefs.setBottomNavOrder(listOf(PreferenceManager.TAB_FAVORITES, PreferenceManager.TAB_RECENTS, PreferenceManager.TAB_CONTACTS))
        screen.settle()
        assertEquals(R.string.nav_favorites, shownTab())
        assertTrue(screen.placeOf(R.string.nav_recents).x > screen.placesOf(name(R.string.nav_favorites)).last().x)
        prefs.setHiddenBottomNavTabs(setOf(PreferenceManager.TAB_FAVORITES, PreferenceManager.TAB_RECORDINGS))
        screen.settle()
        assertFalse(screen.sees(R.string.nav_favorites) || screen.sees(R.string.nav_recordings))
        assertTrue(screen.sees(R.string.nav_voicemail))
    }

    @Test
    fun theTabStaysOnceThePhoneIsTurned() {
        screen.open()
        screen.tap(R.string.nav_voicemail)
        screen.rebuild()
        assertEquals(R.string.nav_voicemail, shownTab())
    }

    @Test
    fun theBarMayShowIconsAlone() {
        prefs.setBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, true)
        screen.open()
        screen.tap(R.string.nav_contacts)
        assertEquals("still told to a screen reader", R.string.nav_contacts, shownTab())
    }

    @Test
    fun theFiltersAreShownOnEveryTabUntilHidden() {
        screen.open()
        assertFalse(screen.sees(R.string.call_sort_newest))
        screen.tap(R.string.content_desc_show_filters)
        assertTrue(screen.sees(R.string.call_sort_newest))
        screen.tap(R.string.nav_recordings)
        assertTrue(screen.sees(R.string.content_desc_hide_filters) && screen.sees(R.string.call_sort_newest))
        screen.tap(R.string.content_desc_hide_filters)
        screen.tap(R.string.nav_recents)
        assertFalse(screen.sees(R.string.call_sort_newest))
    }

    // Its header, on the way down a long list

    private fun openLongList() {
        for (n in 1..60) logCall("04760000%02d".format(n), System.currentTimeMillis() - n * 60_000L)
        screen.open()
        screen.waitUntil("the calls") { screen.sees("04 76 00 00 01") }
    }

    @Test
    fun theHeaderStaysUnlessAskedToLeave() {
        openLongList()
        screen.slide(middle, middle - Offset(0f, 600f))
        assertFalse("it went down", screen.sees("04 76 00 00 01"))
        assertTrue(screen.sees(R.string.settings_title))
    }

    @Test
    fun theHeaderMayLeaveOnTheWayDownAndComeBackOnTheWayUp() {
        prefs.setBoolean(PreferenceManager.KEY_HIDE_HEADER_ON_SCROLL, true)
        openLongList()
        screen.slide(middle, middle - Offset(0f, 600f))
        assertFalse(screen.sees(R.string.settings_title))
        screen.slide(middle, middle + Offset(0f, 300f))
        assertTrue(screen.sees(R.string.settings_title))
        assertFalse("not at the top yet", screen.sees("04 76 00 00 01"))
        screen.slide(middle, middle - Offset(0f, 600f))
        screen.tap(R.string.nav_favorites)
        assertTrue("it is back with another tab", screen.sees(R.string.settings_title))
    }

    /** Whether the clock and the battery are drawn dark, for something light behind them. */
    private val darkIcons get() = WindowCompat.getInsetsController(screen.activity.window, screen.activity.window.decorView).isAppearanceLightStatusBars

    @Test
    fun onceTheHeaderHasLeftTheIconsAboveFollowWhatTheListShows() {
        prefs.setBoolean(PreferenceManager.KEY_HIDE_HEADER_ON_SCROLL, true)
        prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, true)
        prefs.setGlassEffect(false)
        screen.bars = Insets.of(0, 48, 0, 48)
        openLongList()
        for (light in listOf(true, false)) {
            if (!light) {
                RuntimeEnvironment.setQualifiers("+night")
                screen.open()
                screen.waitUntil("the calls") { screen.sees("04 76 00 00 01") }
            }
            assertFalse("light on the violet header", darkIcons)
            screen.drawEachFrame()
            screen.slide(middle, middle - Offset(0f, 600f))
            assertFalse(screen.sees(R.string.settings_title))
            assertEquals(light, darkIcons)
            screen.slide(middle, middle + Offset(0f, 300f))
            assertFalse("the header is back", darkIcons)
        }
    }

    // The search

    private fun search(text: String) {
        screen.tap(R.string.top_bar_search_placeholder)
        screen.type(text)
    }

    @Test
    fun theSearchFindsByNameOrNumber() {
        auk.save("Alice Durand", "0612345678")
        auk.save("Bob Martin", "0476000001")
        screen.open()
        screen.tap(R.string.top_bar_search_placeholder)
        assertTrue(screen.sees(R.string.search_type_to_start))
        assertFalse("the tab is out of reach", screen.sees(R.string.call_sort_newest))
        screen.type("dur")
        screen.waitUntil("one") { screen.sees("Alice Durand") }
        assertFalse(screen.sees("Bob Martin"))
        assertTrue(screen.sees(R.string.search_results_header) && screen.sees("06 12 34 56 78"))
        screen.tap(R.string.action_clear)
        assertTrue(screen.sees(R.string.search_type_to_start))
        screen.type("0476")
        assertTrue(screen.sees("Bob Martin") && !screen.sees("Alice Durand"))
        screen.type("zzz")
        assertTrue(screen.sees(R.string.search_no_results_hint))
        auk.save("Alice Martin", "0476000002")
        screen.type("MAR")
        screen.waitUntil("both, by name") { screen.texts().filter { it.endsWith(" Martin") && !it.startsWith("Appeler") } == listOf("Alice Martin", "Bob Martin") }
        screen.tap("Bob Martin")
        assertTrue("the page of the one tapped", screen.sees("Bob Martin") && screen.sees(R.string.contact_details_video) && !screen.sees("Alice Martin"))
    }

    @Test
    fun whatIsFoundOpensOrIsCalled() {
        auk.save("Alice Durand", "0612345678")
        screen.open()
        search("ali")
        screen.waitUntil("one") { screen.sees("Alice Durand") }
        screen.tap(app.getString(R.string.content_desc_call_named, "Alice Durand"))
        assertEquals("tel:0612345678", placedCalls.single().first)
        screen.tap("Alice Durand")
        assertTrue(screen.sees(R.string.action_edit))
        screen.back()
        assertTrue("the search is as it was left", screen.sees("ali") && screen.sees("Alice Durand"))
    }

    @Test
    fun aContactsSecondNumberLookedForIsTheOneCalled() {
        auk.save("Alice Durand", "0612345678", "0476000001")
        screen.open()
        search("0476")
        screen.waitUntil("her number") { screen.sees("04 76 00 00 01") }
        screen.tap(app.getString(R.string.content_desc_call_named, "Alice Durand"))
        assertEquals("tel:0476000001", placedCalls.single().first)
    }

    @Test
    fun aNumberIsFoundByItsTag() {
        auk.get<NumberTagStore>().set("0476000009", "Plombier", null, null)
        screen.open()
        search("plomb")
        screen.waitUntil("one") { screen.sees("Plombier") }
        assertTrue(screen.sees(R.string.number_tag_search_header) && !screen.sees(R.string.search_results_header))
        screen.tap(R.string.action_call)
        assertEquals("tel:0476000009", placedCalls.single().first)
        screen.tap("04 76 00 00 09")
        assertFalse("its page", screen.sees(R.string.number_tag_search_header))
        assertTrue(screen.sees("04 76 00 00 09") && screen.sees("Plombier"))
    }

    @Test
    fun theSearchClosesWithItsArrowOrTheBackButton() {
        screen.open()
        for (close in listOf({ screen.tap(R.string.action_back) }, { screen.back() })) {
            search("abc")
            assertTrue(screen.sees(R.string.search_no_results_hint))
            close()
            assertEquals(R.string.nav_recents, shownTab())
            assertFalse(screen.sees(R.string.search_no_results_hint) || screen.sees("abc"))
            screen.tap(R.string.top_bar_search_placeholder)
            assertTrue("it starts anew", screen.sees(R.string.search_contacts_placeholder) && !screen.sees("abc"))
            screen.back()
        }
        assertFalse(screen.activity.isFinishing)
    }

    @Test
    fun aTabTappedDuringASearchTakesItsPlace() {
        for (glass in listOf(false, true)) {
            prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, glass)
            prefs.setBoolean(PreferenceManager.KEY_GLASS_EFFECT, glass)
            screen.open()
            for (tab in listOf(R.string.nav_contacts, R.string.nav_contacts, R.string.nav_recents)) {
                search("abc")
                screen.tap(tab)
                assertFalse("the search is closed", screen.sees("abc") || screen.sees(R.string.search_no_results_hint))
                assertEquals(name(tab), name(shownTab()))
                assertTrue(screen.isOn(tab))
            }
        }
    }

    @Test
    fun turningThePhoneKeepsWhatIsSearched() {
        auk.save("Alice Durand", "0612345678")
        screen.open()
        search("ali")
        screen.rebuild()
        screen.waitUntil("one") { screen.sees("Alice Durand") }
        assertTrue(screen.sees("ali"))
    }

    @Test
    fun withoutAccessToTheContactsTheSearchAsksForIt() {
        shadowApp.denyPermissions(Manifest.permission.READ_CONTACTS)
        screen.open()
        screen.tap(R.string.top_bar_search_placeholder)
        assertTrue(screen.sees(R.string.search_contacts_permission_title))
        screen.tap(R.string.action_grant_permission)
        assertEquals(listOf(Manifest.permission.READ_CONTACTS), shadowOf(screen.activity).lastRequestedPermission.requestedPermissions.toList())
        grant(Manifest.permission.READ_CONTACTS)
        screen.answerPermissions(true)
        screen.leave()
        screen.comeBack()
        assertTrue(screen.sees(R.string.search_type_to_start))
    }

    // The side menu

    private fun openWithMenu(swipe: Boolean = false) {
        prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU, true)
        prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, swipe)
        screen.open()
    }
    private val isMenuOpen get() = screen.sees(R.string.drawer_subtitle)

    @Test
    fun theSideMenuStandsInForTheBar() {
        openWithMenu()
        assertFalse("no bar", screen.sees(R.string.nav_contacts))
        assertFalse("in the menu instead", screen.sees(R.string.settings_title))
        screen.tap(R.string.content_desc_open_menu)
        assertTrue(isMenuOpen)
        assertTrue(screen.isOn(R.string.nav_recents))
        assertEquals("each tab, in order", tabs.map(::name), screen.texts().let { texts -> texts.filter(tabs.map(::name)::contains) }.distinct())
        screen.tap(R.string.nav_contacts)
        assertFalse(isMenuOpen)
        assertEquals(R.string.nav_contacts, shownTab())
        screen.tap(R.string.content_desc_open_menu)
        assertTrue(screen.isOn(R.string.nav_contacts))
        screen.back()
        assertFalse(isMenuOpen)
        assertFalse(screen.activity.isFinishing)
    }

    @Test
    fun theSideMenuLeadsToTheTools() {
        openWithMenu()
        val tools = listOf(
            R.string.settings_blocked_numbers_headline, R.string.settings_manage_private_contacts, R.string.settings_speed_dial_title,
            R.string.settings_backup_restore_headline, R.string.settings_title, R.string.settings_about_headline
        )
        for (tool in tools) {
            screen.tap(R.string.content_desc_open_menu)
            screen.tap(tool)
            assertTrue(name(tool), screen.sees(R.string.action_back))
            assertFalse("over the tabs", isMenuOpen || screen.sees(R.string.content_desc_open_menu))
            screen.back()
            assertFalse("closed behind it", isMenuOpen)
        }
    }

    @Test
    fun theSideMenuHidesNamesAndNumbers() {
        auk.save("Alice Durand", "0612345678")
        logCall("0612345678", System.currentTimeMillis())
        openWithMenu()
        screen.waitUntil("the call") { screen.sees("Alice Durand") }
        screen.tap(R.string.content_desc_open_menu)
        screen.tap(R.string.settings_screenshot_mode)
        assertTrue("it stays open", isMenuOpen && prefs.getBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, false))
        screen.back()
        assertFalse("${screen.texts()}", screen.tells("Alice") || screen.tells("Durand") || screen.tells("06 12 34 56 78"))
        screen.tap(R.string.content_desc_open_menu)
        screen.tap(R.string.settings_screenshot_mode)
        screen.back()
        assertTrue(screen.sees("Alice Durand"))
    }

    @Test
    fun aSwipeOpensTheSideMenuOnlyWhenAsked() {
        openWithMenu(swipe = false)
        swipe(toLeft = false)
        assertFalse(isMenuOpen)
        prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, true)
        screen.settle()
        swipe(toLeft = true)
        swipe(toLeft = false)
        assertFalse("the tabs first", isMenuOpen)
        swipe(toLeft = false)
        assertTrue(isMenuOpen)
        screen.slide(Offset(500f, 900f), Offset(50f, 900f))
        assertFalse(isMenuOpen)
    }

    // The call under way

    @Test
    fun aCallUnderWayIsToldAboveTheBarAndLeadsBackToIt() {
        val call = auk.phone.talksTo("0476000001")
        for (menu in listOf(false, true)) {
            prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU, menu)
            screen.open()
            assertTrue(screen.sees(R.string.notif_active_call))
            screen.sent()
            screen.tap(R.string.notif_active_call)
            assertTrue(screen.sent().single().component!!.className.contains("Call"))
        }
        auk.phone.move(call, Call.STATE_DISCONNECTED)
        screen.settle()
        assertFalse(screen.sees(R.string.notif_active_call))
    }

    @Test
    fun itSaysHowLongTheCallHasLasted() {
        val call = auk.phone.rings("0476000001")
        screen.open()
        assertTrue("not under way yet", screen.sees(R.string.call_status_incoming) && !screen.sees(R.string.notif_active_call))
        fun lasted() = screen.texts().firstOrNull { Regex("\\d\\d:\\d\\d").matches(it) }?.split(':')?.let { (minutes, seconds) -> minutes.toInt() * 60 + seconds.toInt() }
        assertEquals("nothing before it is answered", null, lasted())
        auk.phone.move(call, Call.STATE_ACTIVE)
        screen.settle()
        val first = lasted()!!
        // It is told by the real time, unlike the rest of the bench.
        Thread.sleep(1100)
        screen.settle()
        assertTrue("$first then ${lasted()}", lasted()!! > first)
    }

    // With glass

    @Test
    fun withGlassTheBarFloatsAndGivesWayToWhatIsPicked() {
        prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, true)
        prefs.setBoolean(PreferenceManager.KEY_GLASS_EFFECT, true)
        assertTrue(prefs.hasGlassEffect())
        auk.save("Alice Durand", "0612345678")
        logCall("0612345678", System.currentTimeMillis())
        screen.open()
        screen.waitUntil("the call") { screen.sees("Alice Durand") }
        screen.tap(R.string.nav_contacts)
        assertEquals(R.string.nav_contacts, shownTab())
        screen.tap(R.string.nav_recents)
        screen.hold("Alice Durand")
        assertTrue(screen.sees(R.string.content_desc_delete_selected))
        assertFalse(screen.sees(R.string.nav_contacts))
        assertTrue("at the bottom", screen.placeOf(R.string.content_desc_delete_selected).y > 1500)
        screen.back()
        assertTrue(screen.sees(R.string.nav_contacts))
    }
}

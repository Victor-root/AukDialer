package auk.dialer.vroot.controller.util

import android.content.Context
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.AUTO_SPEAKER_AT_START_ONLY
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.AUTO_SPEAKER_FROM_START
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.AUTO_SPEAKER_OFF
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.AUTO_SPEAKER_ONCE_ON
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.BAR_ACCENT_MAX
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.DEFAULT_BOTTOM_NAV_ORDER
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.KEY_BAR_ACCENT
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.KEY_BOTTOM_NAV_HIDDEN
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.KEY_BOTTOM_NAV_ORDER
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.KEY_EDGE_TO_EDGE
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.KEY_FLIP_BOTTOM_NAV
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.KEY_HIDE_HEADER_ON_SCROLL
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.KEY_PLAIN_BARS
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.TAB_CONTACTS
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.TAB_FAVORITES
import auk.dialer.vroot.controller.util.PreferenceManager.Companion.TAB_RECENTS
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
class PreferenceManagerTest {
    private val prefs = PreferenceManager(app)

    @Test
    fun aSettingIsKept() {
        prefs.setInt("i", 3)
        prefs.setBoolean("b", true)
        prefs.setString("s", "x")
        val again = PreferenceManager(app)
        assertEquals(Triple(3, true, "x"), Triple(again.getInt("i", 0), again.getBoolean("b", false), again.getString("s", null)))
        assertEquals(setOf("i", "b", "s"), again.all().keys)
        prefs.setString("s", null)
        assertEquals("default", again.getString("s", "default"))
    }

    /** The call screen shows before the phone is first unlocked: its settings must be readable then. */
    @Test
    fun settingsAreStoredWhereTheyCanBeReadBeforeTheFirstUnlock() {
        prefs.setInt("i", 3)
        val protected = app.createDeviceProtectedStorageContext()
        assertEquals(3, protected.getSharedPreferences("auk_prefs", Context.MODE_PRIVATE).getInt("i", 0))
    }

    @Test
    fun aSettingOfAnotherKindGivesTheDefaultRatherThanACrash() {
        prefs.setString("k", "text")
        assertEquals(7, prefs.getInt("k", 7))
        assertTrue(prefs.getBoolean("k", true))
        prefs.setInt("k", 1)
        assertEquals("d", prefs.getString("k", "d"))
        prefs.setInt(prefs.contactBackgroundIdKey("7"), 1)
        prefs.setInt(prefs.contactBackgroundNumberKey("0612"), 1)
        assertNull(prefs.getContactBackground("7"))
        assertNull(prefs.getContactBackgroundForNumber("0612"))
        assertTrue(prefs.getContactBackgroundEntries().isEmpty())
    }

    @Test
    fun everyChangeIsAnnounced() {
        val before = prefs.settingsChanged.value
        prefs.setInt("i", 3)
        assertEquals(before + 1, prefs.settingsChanged.value)
        assertFalse(prefs.edgeToEdge.value)
        prefs.setBoolean(KEY_EDGE_TO_EDGE, true)
        assertTrue(prefs.edgeToEdge.value)
        assertTrue(PreferenceManager(app).edgeToEdge.value)
        val seen = mutableListOf<String?>()
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key -> seen += key }
        prefs.watch(listener)
        prefs.setInt("other", 1)
        assertEquals(listOf<String?>("other"), seen)
    }

    @Test
    fun theHeaderFiltersFollowTheirSwitch() {
        assertFalse(prefs.showHeaderFilters.value)
        prefs.setShowHeaderFilters(true)
        assertTrue(prefs.showHeaderFilters.value)
        assertTrue(PreferenceManager(app).showHeaderFilters.value)
    }

    @Test
    fun theHeaderHidesOnScrollWithTheFullHeightLookUnlessSaidOtherwise() {
        assertFalse(prefs.hidesHeaderOnScroll())
        prefs.setBoolean(KEY_EDGE_TO_EDGE, true)
        assertTrue(prefs.hidesHeaderOnScroll())
        prefs.setBoolean(KEY_HIDE_HEADER_ON_SCROLL, false)
        assertFalse(prefs.hidesHeaderOnScroll())
    }

    // Bars

    @Test
    fun theBarsTakeTheAccentUnlessAnOlderVersionWasSetPlain() {
        assertEquals(BAR_ACCENT_MAX, prefs.barAccent())
        prefs.setBoolean(KEY_PLAIN_BARS, true)
        assertEquals(0, prefs.barAccent())
        prefs.setInt(KEY_BAR_ACCENT, 4)
        assertEquals(4, prefs.barAccent())
        prefs.setInt(KEY_BAR_ACCENT, 99)
        assertEquals(BAR_ACCENT_MAX, prefs.barAccent())
        prefs.setInt(KEY_BAR_ACCENT, -1)
        assertEquals(0, prefs.barAccent())
    }

    @Test
    fun theGlassTakesTheAccentAwayAndGivesItBack() {
        prefs.setInt(KEY_BAR_ACCENT, 6)
        prefs.setGlassEffect(true)
        assertTrue(prefs.hasGlassEffect())
        assertEquals(0, prefs.barAccent())
        prefs.setGlassEffect(false)
        assertFalse(prefs.hasGlassEffect())
        assertEquals(6, prefs.barAccent())
    }

    @Test
    fun anAccentChosenWithTheGlassOnIsLostWithIt() {
        prefs.setInt(KEY_BAR_ACCENT, 6)
        prefs.setGlassEffect(true)
        prefs.setInt(KEY_BAR_ACCENT, 3)
        prefs.setGlassEffect(false)
        assertEquals(6, prefs.barAccent())
        prefs.setInt(KEY_BAR_ACCENT, 2)
        prefs.setGlassEffect(false)
        assertEquals("nothing to give back twice", 2, prefs.barAccent())
    }

    @Test
    fun anOldInstallWithTheGlassOnHasPlainBars() {
        prefs.setBoolean(PreferenceManager.KEY_GLASS_EFFECT, true)
        assertEquals(0, prefs.barAccent())
    }

    @Test
    @Config(sdk = [30])
    fun beforeAndroid12TheGlassStaysOff() {
        prefs.setGlassEffect(true)
        assertFalse(prefs.hasGlassEffect())
    }

    // Speaker

    @Test
    fun theWaysOfTheAutomaticSpeakerComeBack() {
        assertEquals(AUTO_SPEAKER_OFF, prefs.autoSpeaker)
        for (choice in listOf(AUTO_SPEAKER_ONCE_ON, AUTO_SPEAKER_FROM_START, AUTO_SPEAKER_AT_START_ONLY, AUTO_SPEAKER_FROM_START, AUTO_SPEAKER_AT_START_ONLY, AUTO_SPEAKER_OFF)) {
            prefs.autoSpeaker = choice
            assertEquals(choice, prefs.autoSpeaker)
        }
    }

    // What is remembered of each contact

    @Test
    fun whatIsRememberedOfAContactIsItsOwn() {
        prefs.setLastUsedNumber("7", "1")
        prefs.setFavoriteNumber("7", "2")
        prefs.setFavoriteEmail("7", "a@example.org")
        assertEquals(listOf("1", "2", "a@example.org"), listOf(prefs.getLastUsedNumber("7"), prefs.getFavoriteNumber("7"), prefs.getFavoriteEmail("7")))
        assertEquals(listOf(null, null, null), listOf(prefs.getLastUsedNumber("77"), prefs.getFavoriteNumber("77"), prefs.getFavoriteEmail("77")))
        prefs.setFavoriteNumber("7", null)
        prefs.setFavoriteEmail("7", null)
        assertNull(prefs.getFavoriteNumber("7") ?: prefs.getFavoriteEmail("7"))
    }

    @Test
    fun aContactsSimIsRememberedUntilTakenOff() {
        assertFalse(prefs.hasContactSims())
        prefs.setContactSim("7", "two")
        assertTrue(prefs.hasContactSims())
        assertEquals("two", prefs.getContactSim("7"))
        prefs.setContactSim("7", null)
        assertFalse(prefs.hasContactSims())
    }

    @Test
    fun theOrderOfTheFavouritesIsKept() {
        assertTrue(prefs.getFavoritesOrder().isEmpty())
        prefs.setFavoritesOrder(listOf("9", "p1", "3"))
        assertEquals(listOf("9", "p1", "3"), prefs.getFavoritesOrder())
        prefs.setFavoritesOrder(emptyList())
        assertTrue(prefs.getFavoritesOrder().isEmpty())
    }

    @Test
    fun noAccountChosenIsNotTheSameAsNone() {
        assertNull(prefs.getVisibleAccounts())
        prefs.setVisibleAccounts(emptySet())
        assertEquals(emptySet<String>(), prefs.getVisibleAccounts())
        prefs.setVisibleAccounts(setOf("com.google|a@example.org", "local|local"))
        assertEquals(setOf("com.google|a@example.org", "local|local"), prefs.getVisibleAccounts())
    }

    // Tabs

    @Test
    fun theTabsKeepTheOrderGivenToThem() {
        assertEquals(DEFAULT_BOTTOM_NAV_ORDER, prefs.getBottomNavOrder())
        prefs.setBottomNavOrder(DEFAULT_BOTTOM_NAV_ORDER.reversed())
        assertEquals(DEFAULT_BOTTOM_NAV_ORDER.reversed(), prefs.getBottomNavOrder())
    }

    @Test
    fun aDamagedOrOldTabOrderIsCompleted() {
        prefs.setString(KEY_BOTTOM_NAV_ORDER, " 2, 99,x,2,0")
        val order = prefs.getBottomNavOrder()
        assertEquals(listOf(TAB_CONTACTS, TAB_RECENTS), order.take(2))
        assertEquals("every tab, once", DEFAULT_BOTTOM_NAV_ORDER.sorted(), order.sorted())
    }

    @Test
    fun anOldInstallWithItsTabsReversedKeepsThemSo() {
        prefs.setBoolean(KEY_FLIP_BOTTOM_NAV, true)
        assertEquals(DEFAULT_BOTTOM_NAV_ORDER.reversed(), prefs.getBottomNavOrder())
        prefs.setBottomNavOrder(listOf(TAB_CONTACTS))
        assertEquals(TAB_CONTACTS, prefs.getBottomNavOrder().first())
        prefs.resetBottomNavLayout()
        assertEquals(DEFAULT_BOTTOM_NAV_ORDER, prefs.getBottomNavOrder())
    }

    @Test
    fun hiddenTabsLeaveTheBarButNeverAllOfThem() {
        assertEquals(DEFAULT_BOTTOM_NAV_ORDER, prefs.getVisibleBottomNavTabs())
        prefs.setHiddenBottomNavTabs(setOf(TAB_CONTACTS, TAB_FAVORITES))
        assertEquals(DEFAULT_BOTTOM_NAV_ORDER - setOf(TAB_CONTACTS, TAB_FAVORITES), prefs.getVisibleBottomNavTabs())
        prefs.setHiddenBottomNavTabs(DEFAULT_BOTTOM_NAV_ORDER.toSet())
        assertEquals(listOf(TAB_RECENTS), prefs.getVisibleBottomNavTabs())
        prefs.setString(KEY_BOTTOM_NAV_HIDDEN, "1, x,")
        assertEquals(setOf(TAB_FAVORITES), prefs.getHiddenBottomNavTabs())
        prefs.resetBottomNavLayout()
        assertTrue(prefs.getHiddenBottomNavTabs().isEmpty())
    }

    // Call backgrounds

    @Test
    fun callBackgroundsAreKeptByContactAndByNumber() {
        prefs.setContactBackground("7", "/a")
        prefs.setContactBackgroundForNumber("612345678", "/b")
        assertEquals("/a" to "/b", prefs.getContactBackground("7") to prefs.getContactBackgroundForNumber("612345678"))
        assertEquals(mapOf("contact_background_7" to "/a", "contact_background_num_612345678" to "/b"), prefs.getContactBackgroundEntries())
        assertEquals(mapOf("612345678" to "/b"), prefs.getContactBackgroundNumberEntries())
        prefs.setContactBackground("7", null)
        prefs.setContactBackgroundForNumber("612345678", null)
        assertTrue(prefs.getContactBackgroundEntries().isEmpty())
    }

    @Test
    fun severalCallBackgroundsChangeAtOnceAndNothingElse() {
        prefs.setString("other", "x")
        prefs.setContactBackground("7", "/a")
        prefs.updateContactBackgroundEntries(mapOf("contact_background_7" to null, "contact_background_8" to "/c", "other" to null))
        assertNull(prefs.getContactBackground("7"))
        assertEquals("/c", prefs.getContactBackground("8"))
        assertEquals("x", prefs.getString("other", null))
        val before = prefs.settingsChanged.value
        prefs.updateContactBackgroundEntries(emptyMap())
        prefs.updateContactBackgroundEntries(mapOf("other" to "y"))
        assertEquals(before, prefs.settingsChanged.value)
        assertEquals("x", prefs.getString("other", null))
    }

    @Test
    fun aBlankCallBackgroundIsNone() {
        prefs.setContactBackground("7", " ")
        assertTrue(prefs.getContactBackgroundEntries().isEmpty())
    }
}

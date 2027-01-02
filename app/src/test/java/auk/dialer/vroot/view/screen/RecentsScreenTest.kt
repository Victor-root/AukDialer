package auk.dialer.vroot.view.screen

import android.Manifest
import android.app.NotificationManager
import android.content.ClipboardManager
import android.content.Intent
import android.provider.CallLog.Calls
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.MissedCallNotifier
import auk.dialer.vroot.controller.util.BlockedNumbersManager
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.placedCalls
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class RecentsScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val now = System.currentTimeMillis()
    private val day = 24 * 3_600_000L

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        FakeBlockedNumberProvider.install()
        prefs = auk.get()
    }

    private fun save(name: String, number: String, favorite: Boolean = false, company: String? = null): Contact =
        auk.get<IContactsRepository>().run {
            saveContact(Contact(id = "", name = name, phoneNumbers = listOf(number), company = company))
            getContacts().single { it.name == name }.also { if (favorite) toggleFavorite(it.id, true) }
        }

    /** Opens on the calls logged, once the first of them is read. */
    private fun open(first: String) {
        screen.open()
        screen.waitUntil("the call of $first") { screen.tells(first) }
    }

    /** The callers listed, from top to bottom. */
    private fun callers() = screen.texts().filter { text -> listOf("Alice", "Bob", "04 76 00 00 01", "04 76 00 00 02", "Numéro masqué").any(text::startsWith) }
    private fun filter(label: Int) {
        if (screen.sees(R.string.content_desc_show_filters)) screen.tap(R.string.content_desc_show_filters)
        screen.tap(label)
    }

    @Test
    fun callsAreListedUnderTheirDayTheNewestFirst() {
        save("Alice", "0612345678", company = "Acme")
        logCall("0612345678", now)
        logCall("0476000001", now - 1000)
        logCall("0476000001", now - 2000)
        logCall("0476000002", now - day, Calls.OUTGOING_TYPE)
        logCall("", now - day - 1000, presentation = Calls.PRESENTATION_RESTRICTED)
        open("Alice")
        assertEquals(listOf("Alice", "04 76 00 00 01 (2)", "04 76 00 00 02", "Numéro masqué"), callers())
        val told = screen.texts()
        assertTrue("$told", told.indexOf("Aujourd’hui") in 0 until told.indexOf("Alice"))
        assertTrue("$told", told.indexOf("Hier") in told.indexOf("04 76 00 00 01 (2)")..told.indexOf("04 76 00 00 02"))
        assertTrue("$told", "Acme" in told)
    }

    @Test
    fun filtersKeepOneKindOfCalls() {
        save("Alice", "0612345678")
        logCall("0612345678", now, Calls.MISSED_TYPE)
        logCall("0476000001", now - 1000, Calls.INCOMING_TYPE)
        logCall("0476000002", now - 2000, Calls.OUTGOING_TYPE)
        open("Alice")
        for ((label, expected) in listOf(
            R.string.filter_missed to listOf("Alice"), R.string.filter_incoming to listOf("04 76 00 00 01"),
            R.string.filter_outgoing to listOf("04 76 00 00 02"), R.string.filter_all to listOf("Alice", "04 76 00 00 01", "04 76 00 00 02")
        )) {
            filter(label)
            assertEquals(expected, callers())
            assertTrue(screen.isOn(label))
        }
        // The tab of the same name is below.
        val (chip, tab) = screen.placesOf(app.getString(R.string.nav_contacts))
        assertTrue(chip.y < tab.y)
        screen.touchAt(chip)
        assertEquals("only those of contacts", listOf("Alice"), callers())
        prefs.setBoolean(PreferenceManager.KEY_RECENTS_FAVORITES_COLLAPSED, true)
        screen.tap(R.string.content_desc_hide_filters)
        assertFalse(screen.sees(R.string.filter_missed))
    }

    @Test
    fun aRowOfCallsOfSeveralKindsIsFoundUnderEach() {
        logCall("0476000001", now, Calls.MISSED_TYPE)
        logCall("0476000001", now - 1000, Calls.INCOMING_TYPE)
        open("04 76 00 00 01")
        assertEquals(listOf("04 76 00 00 01 (2)"), callers())
        filter(R.string.filter_missed)
        assertEquals(listOf("04 76 00 00 01"), callers())
        filter(R.string.filter_incoming)
        assertEquals(listOf("04 76 00 00 01"), callers())
        filter(R.string.filter_outgoing)
        assertTrue(screen.sees(R.string.recents_empty_call_log))
    }

    @Test
    fun theyCanBeSorted() {
        save("Alice", "0612345678")
        logCall("0476000001", now)
        logCall("0612345678", now - 1000)
        logCall("0476000002", now - 2000)
        logCall("0612345678", now - 3000)
        open("04 76 00 00 01")
        fun sortedBy(choice: Int, current: Int): List<String> {
            screen.tap(current)
            screen.tap(choice)
            return callers()
        }
        screen.tap(R.string.content_desc_show_filters)
        assertEquals(listOf("Alice", "04 76 00 00 02", "Alice", "04 76 00 00 01"), sortedBy(R.string.call_sort_oldest, R.string.call_sort_newest))
        assertEquals(listOf("Alice (2)", "04 76 00 00 01", "04 76 00 00 02"), sortedBy(R.string.call_sort_most_called, R.string.call_sort_oldest))
        assertEquals("Alice (2)", sortedBy(R.string.call_sort_name, R.string.call_sort_most_called).first())
        assertTrue(screen.sees("A"))
    }

    @Test
    fun blockedCallsAreListedOnlyWhenAsked() {
        logCall("0476000001", now)
        logCall("0476000002", now - 1000, Calls.BLOCKED_TYPE)
        open("04 76 00 00 01")
        assertEquals(listOf("04 76 00 00 01"), callers())
        prefs.setInt(PreferenceManager.KEY_BLOCK_LOG_VISIBILITY, 1)
        screen.settle()
        assertEquals(listOf("04 76 00 00 01", "04 76 00 00 02"), callers())
    }

    @Test
    fun aCallIsAnsweredWithACallOnItsButton() {
        save("Alice", "0612345678")
        logCall("0476000001", now)
        logCall("0612345678", now - 1000)
        open("Alice")
        screen.tap(R.string.action_call)
        screen.tap(R.string.action_call, 1)
        assertEquals(listOf("tel:0476000001" to null, "tel:0612345678" to null), placedCalls)
    }

    @Test
    fun aCallerOpensOnTheirPage() {
        save("Alice", "0612345678")
        logCall("0612345678", now)
        open("Alice")
        screen.tap("Alice")
        screen.waitUntil("her page") { screen.sees(R.string.action_edit) }
        assertTrue(screen.sees("06 12 34 56 78"))
        screen.back()
        assertTrue(screen.isOn(R.string.nav_recents))
    }

    // Selected calls

    @Test
    fun selectedCallsAreDeletedOnceConfirmed() {
        for (at in 0L..2) logCall("0476000001", now - at)
        logCall("0476000002", now - 5000)
        open("04 76 00 00 01")
        screen.hold("04 76 00 00 01 (3)")
        assertTrue("${screen.texts()}", screen.sees("1"))
        screen.tap(R.string.content_desc_delete_selected)
        assertTrue("the calls are counted, not the rows: ${screen.texts()}", screen.tells("3"))
        screen.tap(R.string.action_cancel)
        assertEquals(4, auk.calls.rows("SELECT 1 FROM calls").size)
        screen.tap(R.string.content_desc_delete_selected)
        screen.tap(R.string.action_delete)
        screen.waitUntil("they are gone") { callers() == listOf("04 76 00 00 02") }
        assertEquals(listOf(listOf("0476000002")), auk.calls.rows("SELECT number FROM calls"))
        assertFalse(screen.sees(R.string.content_desc_delete_selected))
    }

    @Test
    fun aTapAddsToTheSelectionOrTakesAwayFromItAndBackLeavesIt() {
        logCall("0476000001", now)
        logCall("0476000002", now - 5000)
        open("04 76 00 00 01")
        screen.hold("04 76 00 00 01")
        screen.tap("04 76 00 00 02")
        assertTrue("${screen.texts()}", screen.sees("2"))
        screen.tap("04 76 00 00 01")
        assertTrue(screen.sees("1"))
        screen.back()
        assertTrue(screen.sees(R.string.settings_title))
        screen.hold("04 76 00 00 01")
        screen.tap(R.string.action_clear_selection)
        assertTrue(screen.sees(R.string.settings_title))
    }

    @Test
    fun noPlaceBetweenTwoCallsIsDeaf() {
        logCall("0476000001", now)
        logCall("0476000002", now - 5000)
        logCall("0476000003", now - 9000)
        open("04 76 00 00 01")
        // Kept selected, so that each touch selects or not.
        screen.hold("04 76 00 00 03")
        val (top, bottom) = listOf("04 76 00 00 01", "04 76 00 00 02").map(screen::placeOf)
        for (part in 1..11) {
            val before = screen.picture()
            screen.touchAt(top + (bottom - top) * (part / 12f))
            assertFalse("nothing at $part/12", screen.picture().sameAs(before))
        }
    }

    @Test
    fun theCallsSelectedStandOut() {
        logCall("0476000001", now)
        logCall("0476000002", now - 5000)
        open("04 76 00 00 01")
        fun looks() = listOf("04 76 00 00 01", "04 76 00 00 02").map(screen::lineOf)
        val (one, other) = looks()
        fun standOut() = looks().zip(listOf(one, other)) { now, before -> !now.sameAs(before) }
        screen.hold("04 76 00 00 01")
        assertEquals(listOf(true, false), standOut())
        screen.tap("04 76 00 00 02")
        assertEquals(listOf(true, true), standOut())
        screen.tap("04 76 00 00 01")
        assertEquals(listOf(false, true), standOut())
        screen.back()
        assertEquals(listOf(false, false), standOut())
    }

    @Test
    fun aNumberCanBeCopiedSavedOrBlockedFromThere() {
        logCall("0476000001", now)
        open("04 76 00 00 01")
        screen.hold("04 76 00 00 01")
        screen.tap(R.string.action_copy_number)
        assertEquals("0476000001", app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())

        screen.hold("04 76 00 00 01")
        screen.tap(R.string.contact_add_to_contacts)
        assertTrue("${screen.texts()}", screen.sees(R.string.action_save))
        assertTrue("${screen.texts()}", screen.tells("0476000001") || screen.tells("04 76 00 00 01"))
        screen.back()
        assertTrue(screen.isOn(R.string.nav_recents))

        screen.hold("04 76 00 00 01")
        screen.tap(R.string.action_block_number)
        screen.tap(R.string.action_block)
        screen.waitUntil("it is blocked") { BlockedNumbersManager.isBlocked(app, "0476000001") }
    }

    @Test
    fun aContactIsNeitherAddedAgainNorTagged() {
        save("Alice", "0612345678")
        logCall("0612345678", now)
        open("Alice")
        screen.hold("Alice")
        assertFalse(screen.sees(R.string.contact_add_to_contacts))
        assertFalse(screen.sees(R.string.number_tag_add))
    }

    @Test
    fun aTagIsShownWithItsNumberAndCanBeChanged() {
        logCall("0476000001", now)
        open("04 76 00 00 01")
        screen.hold("04 76 00 00 01")
        screen.tap(R.string.number_tag_add)
        screen.type(R.string.number_tag_label, "Livreur")
        screen.tap(R.string.action_save)
        screen.waitUntil("the tag") { screen.tells("Livreur") }
        assertEquals("Livreur", auk.get<NumberTagStore>().find("0476000001")!!.label)
        screen.hold("04 76 00 00 01")
        screen.tap(R.string.number_tag_add)
        screen.tap(R.string.number_tag_remove)
        screen.waitUntil("no tag any more") { !screen.tells("Livreur") }
    }

    // Favorites above the calls

    @Test
    fun favoritesAreAboveTheCallsAndCallOnATap() {
        save("Bob Martin", "0476000002", favorite = true)
        logCall("0476000001", now)
        open("Bob")
        screen.tap("B")
        assertEquals(listOf("tel:0476000002" to null), placedCalls)
        screen.tap(R.string.favorites_collapse)
        assertFalse(screen.sees("Bob"))
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_RECENTS_FAVORITES_COLLAPSED, false))
        screen.tap(R.string.favorites_expand)
        assertTrue(screen.sees("Bob"))
        prefs.setBoolean(PreferenceManager.KEY_MERGE_FAVORITES_RECENTS, false)
        screen.settle()
        assertFalse(screen.sees("Bob"))
        assertFalse(screen.sees(R.string.favorites_collapse))
    }

    @Test
    fun anotherFavoriteCanBeAddedFromThere() {
        save("Bob", "0476000002", favorite = true)
        save("Alice", "0612345678")
        open("Bob")
        screen.tap(R.string.favorites_add_button)
        assertTrue(screen.sees("Alice"))
        screen.type(R.string.search_contacts_placeholder, "zzz")
        assertFalse(screen.sees("Alice"))
        assertTrue(screen.sees(R.string.search_no_results_title))
        screen.type(R.string.search_contacts_placeholder, "ali")
        screen.tap("Alice")
        val repository = auk.get<IContactsRepository>()
        screen.waitUntil("she is one") { repository.getContacts().filter { it.isFavorite }.map { it.name }.toSet() == setOf("Alice", "Bob") }
    }

    private fun favorites() = auk.get<IContactsRepository>().getContacts().filter { it.isFavorite }.map { it.name }.toSet()
    /** The first names under the circles, from the left. */
    private fun circles() = listOf("Alice", "Bob", "Chloé").filter(screen::sees).sortedBy { screen.placeOf(it).x }

    @Test
    fun heldTheyCanBeTakenOffAndNoLongerCall() {
        listOf("Alice", "Bob", "Chloé").forEachIndexed { index, name -> save(name, "047600000$index", favorite = true) }
        prefs.setFavoritesOrder(auk.get<IContactsRepository>().getContacts().sortedByDescending { it.name }.map { it.id })
        open("Chloé")
        assertEquals("in the order they were put in", listOf("Chloé", "Bob", "Alice"), circles())
        screen.hold("A")
        assertFalse("no more added meanwhile", screen.sees(R.string.favorites_add_button))
        screen.tap("B")
        assertEquals(emptyList<Any>(), placedCalls)
        screen.tap(R.string.content_desc_remove_favorite, 1)
        screen.waitUntil("one is no longer") { favorites() == setOf("Alice", "Chloé") }
        screen.waitUntil("the row follows") { circles() == listOf("Chloé", "Alice") }
        screen.tap(R.string.action_done)
        assertTrue(screen.sees(R.string.favorites_add_button))
        assertFalse(screen.sees(R.string.content_desc_remove_favorite))
        screen.tap("A")
        assertEquals("tel:0476000000", placedCalls.single().first)
    }

    @Test
    fun heldTheyCanBeTakenOffOrPutInAnotherOrder() {
        listOf("Alice", "Bob", "Chloé").forEachIndexed { index, name -> save(name, "047600000$index", favorite = true) }
        open("Chloé")
        assertEquals(listOf("Alice", "Bob", "Chloé"), circles())
        screen.hold("A")
        assertFalse("no more added meanwhile", screen.sees(R.string.favorites_add_button))
        screen.tap("B")
        assertEquals("they no longer call", emptyList<Any>(), placedCalls)
        screen.carry(screen.placeOf("A"), screen.placeOf("C").let { it.copy(x = it.x + 40) })
        assertEquals(listOf("Bob", "Chloé", "Alice"), circles())
        screen.tap(R.string.content_desc_remove_favorite, 1)
        screen.waitUntil("one is no longer") { favorites() == setOf("Alice", "Bob") }
        screen.waitUntil("the row follows") { circles() == listOf("Bob", "Alice") }
        screen.tap(R.string.action_done)
        assertTrue(screen.sees(R.string.favorites_add_button))
        assertFalse(screen.sees(R.string.content_desc_remove_favorite))
        screen.tap("B")
        assertEquals("tel:0476000001", placedCalls.single().first)
        screen.rebuild()
        screen.waitUntil("the order is kept") { circles() == listOf("Bob", "Alice") }
    }

    @Test
    fun theLastOneTakenOffTheNextIsNotBeingEdited() {
        val bob = save("Bob", "0476000002", favorite = true)
        logCall("0476000001", now)
        open("Bob")
        screen.hold("B")
        screen.tap(R.string.content_desc_remove_favorite)
        screen.waitUntil("none left") { favorites().isEmpty() && !screen.sees(R.string.favorites_collapse) }
        auk.get<IContactsRepository>().toggleFavorite(bob.id, true)
        screen.waitUntil("he is back") { screen.sees("Bob") }
        assertFalse(screen.sees(R.string.content_desc_remove_favorite))
    }

    // What came in the meantime

    @Test
    fun seenTheMissedCallsAreNoLongerNotified() {
        save("Bob", "0476000002")
        fun miss() = MissedCallNotifier.notify(app, "0612345678", "Alice", null, null)
        fun notified() = shadowOf(app.getSystemService(NotificationManager::class.java)).size()
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS)
        screen.open()
        miss()
        screen.settle()
        assertEquals("the contacts are in front", 1, notified())
        screen.tap(R.string.nav_recents)
        assertEquals(0, notified())
        screen.leave()
        miss()
        screen.settle()
        assertEquals("the app is not in front", 1, notified())
        screen.comeBack()
        assertEquals(0, notified())
    }

    @Test
    fun aCallComesInTheListByItself() {
        logCall("0476000001", now - 1000)
        open("04 76 00 00 01")
        logCall("0476000002", now)
        screen.waitUntil("the second") { callers() == listOf("04 76 00 00 02", "04 76 00 00 01") }
    }

    // A long history

    @Test
    fun anotherFilterIsReadFromItsTopAndAButtonGoesBackThere() {
        for (i in 0..29) logCall("0476%06d".format(i), now - i * 60_000, if (i % 2 == 0) Calls.INCOMING_TYPE else Calls.OUTGOING_TYPE)
        open("04 76 00 00 00")
        fun first() = screen.texts().first { it.startsWith("04 76") }
        assertFalse(screen.sees(R.string.content_desc_scroll_to_top))
        screen.scrollTo("04 76 00 00 29")
        assertFalse(screen.sees("04 76 00 00 00"))
        filter(R.string.filter_outgoing)
        assertEquals("04 76 00 00 01", first())
        screen.scrollTo("04 76 00 00 29")
        screen.tap(R.string.content_desc_scroll_to_top)
        assertEquals("04 76 00 00 01", first())
    }

    @Test
    fun aHiddenNumberHasNoPageNorButtonToCallIt() {
        logCall("", now, presentation = Calls.PRESENTATION_RESTRICTED)
        open("Numéro masqué")
        screen.tap("Numéro masqué")
        assertTrue(screen.isOn(R.string.nav_recents))
        screen.hold("Numéro masqué")
        for (label in listOf(R.string.action_copy_number, R.string.contact_add_to_contacts, R.string.number_tag_add)) assertFalse(app.getString(label), screen.sees(label))
    }

    @Test
    fun pulledDownTheyAreReadAgain() {
        logCall("0476000001", now)
        open("04 76 00 00 01")
        // Changed without a word, as a call log restored by another app may be.
        auk.calls.run { rows("UPDATE calls SET number = '0476000002' RETURNING _id") }
        screen.settle(5)
        assertEquals(listOf("04 76 00 00 01"), callers())
        val row = screen.placeOf("04 76 00 00 01")
        screen.slide(row, row.copy(y = row.y + 800))
        screen.waitUntil("read again") { callers() == listOf("04 76 00 00 02") }
    }

    // Taken off the bar

    @Test
    fun onItsOwnItFiltersAndSelectsAllTheSame() {
        prefs.setHiddenBottomNavTabs(setOf(PreferenceManager.TAB_RECENTS))
        logCall("0476000001", now, Calls.MISSED_TYPE)
        logCall("0476000002", now - 5000, Calls.INCOMING_TYPE)
        screen.open(Intent("auk.dialer.vroot.ACTION_VIEW_RECENTS"))
        screen.waitUntil("the calls") { callers().size == 2 }
        assertTrue("under its own name", screen.sees(R.string.nav_recents))
        assertFalse("without the tabs", screen.sees(R.string.nav_favorites))
        filter(R.string.filter_missed)
        assertEquals(listOf("04 76 00 00 01"), callers())
        filter(R.string.filter_all)
        screen.hold("04 76 00 00 02")
        assertFalse("the choice takes the place of the title", screen.sees(R.string.nav_recents))
        screen.tap(R.string.content_desc_delete_selected)
        screen.tap(R.string.action_delete)
        screen.waitUntil("one is left") { callers() == listOf("04 76 00 00 01") }
        assertTrue(screen.sees(R.string.nav_recents))
        screen.back()
        assertTrue(screen.isOn(R.string.nav_favorites) || screen.isOn(R.string.nav_contacts))
    }

    // Without the right to read them

    @Test
    fun withoutAccessTheScreenAsksForItAndListsThemOnceGiven() {
        logCall("0476000001", now)
        shadowApp.denyPermissions(Manifest.permission.READ_CALL_LOG)
        screen.open()
        assertTrue("${screen.texts()}", screen.sees(R.string.recents_permission_title))
        screen.tap(R.string.action_grant_permission)
        shadowApp.grantPermissions(Manifest.permission.READ_CALL_LOG)
        screen.answerPermissions(granted = true)
        screen.waitUntil("the call") { callers() == listOf("04 76 00 00 01") }
    }
}

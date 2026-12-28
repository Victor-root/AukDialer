package auk.dialer.vroot.view.screen

import android.Manifest
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.ContactSort
import auk.dialer.vroot.modal.data.FavoritesLayout
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class FavoritesScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var contacts: IContactsRepository
    private val people = listOf("Alice Zola", "Bob Martin", "Chloé Durand")

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        prefs = auk.get()
        contacts = auk.get()
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_FAVORITES)
    }

    private fun save(name: String, number: String) = auk.save(name, number).also { contacts.toggleFavorite(it, true) }
    private fun saveAll() = people.mapIndexed { index, name -> save(name, "047600000$index") }
    private fun open() {
        screen.open()
        screen.waitUntil("the favourites") { shown().isNotEmpty() }
    }
    /** From left to right, then down: the names of a row are not at the same height to the pixel. */
    private fun shown() = people.filter(screen::sees).sortedBy { name -> screen.placeOf(name).let { it.x + (it.y / 100).toInt() * 10_000 } }
    private fun sortBy(choice: Int) {
        if (screen.sees(R.string.content_desc_show_filters)) screen.tap(R.string.content_desc_show_filters)
        val current = listOf(R.string.favorites_sort_manual, R.string.call_sort_name, R.string.call_sort_most_called).first(screen::sees)
        screen.tap(current)
        screen.tap(choice)
        screen.back()
    }

    @Test
    fun oneOpensOnATapAndIsCalledWhenHeld() {
        saveAll()
        auk.save("Dan Petit", "0612345678")
        open()
        assertFalse("not a favourite", screen.sees("Dan Petit"))
        screen.hold("B")
        assertEquals(listOf("tel:0476000001"), placedCalls.map { it.first })
        screen.tap("A")
        screen.waitUntil("her page") { screen.sees(R.string.action_edit) && screen.sees("04 76 00 00 00") }
    }

    @Test
    fun theyAreCarriedToAnotherPlaceAndKeepIt() {
        saveAll()
        open()
        assertEquals(people, shown())
        screen.tap(R.string.action_edit)
        assertTrue(screen.sees(R.string.favorites_drag_to_reorder))
        screen.carry(screen.placeOf("A"), screen.placeOf("C").let { it.copy(x = it.x + 20) })
        val moved = listOf("Bob Martin", "Chloé Durand", "Alice Zola")
        assertEquals(moved, shown())
        screen.tap(R.string.action_done)
        assertFalse(screen.sees(R.string.favorites_drag_to_reorder))
        assertEquals(moved, prefs.getFavoritesOrder().map { auk.get<IContactsRepository>().getContactById(it)!!.name })
        open()
        screen.waitUntil("found as they were left") { shown() == moved }
        assertEquals("nobody was called", emptyList<Any>(), placedCalls)
    }

    @Test
    fun oneIsTakenOffWhileEditing() {
        saveAll()
        open()
        screen.tap(R.string.action_edit)
        screen.tap(R.string.content_desc_remove_favorite, 1)
        screen.waitUntil("he is no longer") { contacts.getContacts().filter { it.isFavorite }.map { it.name }.toSet() == setOf("Alice Zola", "Chloé Durand") }
        screen.waitUntil("the page follows") { shown() == listOf("Alice Zola", "Chloé Durand") }
        assertEquals("still a contact", 3, contacts.getContacts().size)
    }

    @Test
    fun theyAreSortedByNameOrByHowOftenTheyAreCalled() {
        saveAll()
        val now = System.currentTimeMillis()
        repeat(3) { logCall("0476000002", now - it * 1000) }
        logCall("0476000001", now)
        open()
        sortBy(R.string.call_sort_most_called)
        screen.waitUntil("the most called first") { shown() == listOf("Chloé Durand", "Bob Martin", "Alice Zola") }
        assertFalse("their order is not the user's to set", screen.sees(R.string.action_edit))
        sortBy(R.string.call_sort_name)
        assertEquals(people, shown())
        prefs.setInt(PreferenceManager.KEY_CONTACT_SORT_ORDER, ContactSort.LAST_NAME)
        screen.waitUntil("by their last name") { shown() == listOf("Chloé Durand", "Bob Martin", "Alice Zola") }
    }

    @Test
    fun shownAsAListEachHasAButtonToCall() {
        saveAll()
        prefs.setInt(PreferenceManager.KEY_FAVORITES_LAYOUT, FavoritesLayout.List.ordinal)
        open()
        assertEquals(people, shown())
        assertFalse(screen.sees(R.string.action_edit))
        screen.tap(R.string.action_call, 1)
        assertEquals(listOf("tel:0476000001"), placedCalls.map { it.first })
        screen.tap("Alice Zola")
        screen.waitUntil("her page") { screen.sees(R.string.action_edit) }
    }

    @Test
    fun withSeveralNumbersTheOneToCallIsAskedUnlessOneIsSet() {
        val alice = auk.save("Alice Zola", "0612345678", "0476000001").also { contacts.toggleFavorite(it, true) }
        open()
        screen.hold("A")
        assertTrue(screen.sees(R.string.select_number_title))
        assertEquals(emptyList<Any>(), placedCalls)
        screen.tap("04 76 00 00 01")
        assertEquals("tel:0476000001", placedCalls.last().first)
        prefs.setFavoriteNumber(alice, "0612345678")
        screen.hold("A")
        assertEquals("tel:0612345678", placedCalls.last().first)
        assertEquals(2, placedCalls.size)
    }

    @Test
    fun withoutAnyItSaysHowToAddOne() {
        screen.open()
        screen.waitUntil("it says so") { screen.sees(R.string.favorites_empty_title) }
    }

    @Test
    fun withoutAccessToTheContactsItAsksForIt() {
        saveAll()
        shadowApp.denyPermissions(Manifest.permission.READ_CONTACTS)
        screen.open()
        assertTrue(screen.sees(R.string.favorites_permission_title))
        screen.tap(R.string.action_grant_permission)
        shadowApp.grantPermissions(Manifest.permission.READ_CONTACTS)
        screen.answerPermissions(granted = true)
        screen.waitUntil("they are there") { shown() == people }
    }
}

package auk.dialer.vroot.view.screen

import android.Manifest
import android.accounts.Account
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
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
class ContactsScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var contacts: IContactsRepository
    private val people = listOf("Alice Martin", "Bob Durand", "Chloé Zola")

    @Before
    fun setUp() {
        auk.setUpPhone()
        auk.get<PreferenceManager>().setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS)
        contacts = auk.get()
    }

    private fun save(name: String, number: String = "0612345678", account: String? = null, private: Boolean = false) = contacts.saveContact(
        Contact(
            id = "", name = name, givenName = name.substringBefore(' '), familyName = name.substringAfter(' ', "").ifEmpty { null }, phoneNumbers = listOf(number),
            accountName = account, accountType = account?.let { "com.google" }, isPrivate = private
        )
    )

    private fun open() {
        screen.open()
        screen.waitUntil("the contacts") { listed().isNotEmpty() }
    }

    private fun listed() = screen.texts().filter { text -> people.any { it in text || it.split(' ').reversed().joinToString(", ") in text } }
    private fun stored() = contacts.getContacts().map { it.name to it.isPrivate }.toSet()

    @Test
    fun theyAreListedByNameUnderTheirLetter() {
        people.shuffled().forEach { save(it) }
        open()
        assertEquals(people, listed())
        val told = screen.texts()
        assertTrue("$told", told.indexOf("A") < told.indexOf("Alice Martin"))
        assertTrue(screen.sees("Z").not())
    }

    @Test
    fun theyCanBeSortedAndShownByTheirLastName() {
        people.forEach { save(it) }
        open()
        screen.tap(R.string.content_desc_show_filters)
        screen.tap(R.string.contact_sort_first_name)
        screen.tap(R.string.contact_sort_last_name)
        screen.tap(R.string.contact_display_last_first)
        screen.back()
        assertEquals(listOf("Durand, Bob", "Martin, Alice", "Zola, Chloé"), listed())
        assertTrue("${screen.texts()}", screen.sees("Z"))
    }

    @Test
    fun aFilterKeepsThoseOfOnePlace() {
        addAccounts(Account("alice@example.org", "com.google"))
        save("Alice Martin", account = "alice@example.org")
        save("Bob Durand")
        save("Chloé Zola", private = true)
        open()
        screen.waitUntil("all three") { listed().size == 3 }
        fun kept(choice: String): List<String> {
            screen.tap(shownFilter())
            screen.tap(choice)
            return listed()
        }
        screen.tap(R.string.content_desc_show_filters)
        assertEquals(listOf("Bob Durand"), kept(string(R.string.label_local_memory)))
        assertEquals(listOf("Chloé Zola"), kept(string(R.string.contact_filter_private)))
        assertEquals(listOf("Alice Martin"), kept("alice@example.org"))
        assertEquals(people, kept(string(R.string.filter_all)))
    }

    private fun string(id: Int) = app.getString(id)
    /** The chip that opens the filters says the one chosen, beside the one for the order. */
    private fun shownFilter() = screen.texts().let { it[it.indexOf(string(R.string.contact_sort_first_name)) + 1] }

    @Test
    fun oneOpensOnItsPage() {
        save("Bob Durand", "0476000001")
        open()
        screen.tap("Bob Durand")
        screen.waitUntil("his page") { screen.sees("04 76 00 00 01") }
    }

    @Test
    fun theButtonOpensAnEmptyForm() {
        save("Bob Durand")
        open()
        screen.tap(R.string.action_add_contact)
        assertTrue(screen.sees(R.string.contact_create_title))
        assertFalse(screen.tells("Bob"))
    }

    @Test
    fun selectedOnesAreDeletedOnceConfirmed() {
        people.forEach { save(it) }
        open()
        screen.hold("Alice Martin")
        screen.tap("Chloé Zola")
        assertTrue(screen.sees("2"))
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_cancel)
        assertEquals(3, contacts.getContacts().size)
        screen.tap(R.string.action_delete)
        // The one of the dialog, over the one of the bar.
        screen.tap(R.string.action_delete, 1)
        screen.waitUntil("they are gone") { contacts.getContacts().map { it.name } == listOf("Bob Durand") }
        screen.waitUntil("the list follows") { listed() == listOf("Bob Durand") }
        assertTrue("the selection is over", screen.sees(R.string.settings_title))
    }

    @Test
    fun selectedOnesCanBeMovedIntoTheAppAndBack() {
        people.forEach { save(it) }
        open()
        screen.hold("Alice Martin")
        screen.tap("Bob Durand")
        screen.tap(R.string.content_desc_move)
        screen.tap(R.string.contact_move_private_storage_title)
        val moved = setOf("Alice Martin" to true, "Bob Durand" to true, "Chloé Zola" to false)
        screen.waitUntil("two are private") { stored() == moved }
        screen.waitUntil("the list follows") { listed().size == 3 }
        screen.hold("Bob Durand")
        screen.tap(R.string.content_desc_move)
        screen.tap(R.string.label_local_memory)
        screen.waitUntil("one is back") { stored() == setOf("Alice Martin" to true, "Bob Durand" to false, "Chloé Zola" to false) }
    }

    @Test
    fun backLeavesTheSelection() {
        save("Bob Durand")
        open()
        screen.hold("Bob Durand")
        assertTrue(screen.sees(R.string.content_desc_move))
        screen.back()
        assertFalse(screen.sees(R.string.content_desc_move))
        assertTrue(screen.sees("Bob Durand"))
    }

    @Test
    fun withoutAnyItSaysSo() {
        screen.open()
        screen.waitUntil("it says so") { screen.sees(R.string.contacts_empty_title) }
    }

    @Test
    fun withoutAccessItAsksForIt() {
        shadowApp.denyPermissions(Manifest.permission.READ_CONTACTS)
        screen.open()
        assertTrue("${screen.texts()}", screen.sees(R.string.contacts_permission_rationale))
    }

    // Looking for one

    @Test
    fun theSearchFindsByNameByNumberAndWithoutAccents() {
        save("Alice Martin", "0612345678")
        save("Bob Durand", "0476000001")
        save("Chloé Zola", "0698765432")
        open()
        screen.tap(R.string.top_bar_search_placeholder)
        fun found(query: String): List<String> {
            screen.type(query)
            return listed()
        }
        assertEquals(listOf("Chloé Zola"), found("chloe"))
        assertEquals(listOf("Bob Durand"), found("04 76"))
        assertEquals(listOf("Alice Martin"), found("martin"))
        assertEquals(emptyList<String>(), found("nobody"))
    }
}

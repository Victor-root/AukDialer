package auk.dialer.vroot.view.screen

import androidx.compose.ui.geometry.Offset
import android.Manifest
import android.accounts.Account
import android.provider.ContactsContract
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
import org.robolectric.Shadows.shadowOf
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

    private fun listed() = screen.texts().filter { text -> !text.startsWith("Appeler ") && people.any { it in text || it.split(' ').reversed().joinToString(", ") in text } }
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
    fun theSheetFollowsTheFingerAndGoesUpAPartOfTheWay() {
        save("Bob Durand")
        open()
        screen.tap(R.string.content_desc_show_filters)
        screen.tap(R.string.contact_sort_first_name)
        val density = app.resources.displayMetrics.density
        val rest = screen.placeOf(R.string.contact_sort_title).y
        val grip = screen.placeOf(R.string.contact_display_last_first).run { copy(y = y + 46 * density) }
        screen.slide(grip, grip.copy(y = grip.y * 0.9f))
        assertEquals("let go too soon it comes back", rest, screen.placeOf(R.string.contact_sort_title).y, 1f)
        screen.slide(grip, grip.copy(y = grip.y * 0.3f))
        assertFalse(screen.sees(R.string.contact_sort_title))
        assertTrue(screen.sees("Bob Durand"))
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
        screen.tap(R.string.action_delete)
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
        open()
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
    fun withoutAccessItAsksForItAndListsThemOnceGiven() {
        save("Bob Durand")
        shadowApp.denyPermissions(Manifest.permission.READ_CONTACTS)
        screen.open()
        assertTrue("${screen.texts()}", screen.sees(R.string.contacts_permission_rationale))
        assertFalse(screen.sees("Bob Durand"))
        screen.tap(R.string.action_grant_permission_lower)
        shadowApp.grantPermissions(Manifest.permission.READ_CONTACTS)
        screen.answerPermissions(granted = true)
        screen.waitUntil("he is listed") { screen.sees("Bob Durand") }
        assertFalse(screen.sees(R.string.contacts_permission_rationale))
    }

    @Test
    fun selectedOnesCanBeMovedToAnAccount() {
        addAccounts(Account("alice@example.org", "com.google"))
        people.forEach { save(it) }
        open()
        screen.hold("Alice Martin")
        screen.tap("Bob Durand")
        screen.tap("Bob Durand")
        screen.tap(R.string.content_desc_move)
        screen.tap("alice@example.org")
        fun homes() = contacts.getContacts().associate { it.name to it.accountName }
        screen.waitUntil("she is in the account") { homes()["Alice Martin"] == "alice@example.org" }
        assertEquals("the one left out stays", setOf(null), homes().filterKeys { it != "Alice Martin" }.values.toSet())
        assertFalse("the selection is over", screen.sees(R.string.content_desc_move))
    }

    // A long list

    private val crowd = ('A'..'F').flatMap { letter -> (1..8).map { "$letter$letter$letter number$it" } }
    private fun openCrowd() {
        crowd.forEach { save(it) }
        screen.open()
        screen.waitUntil("the first of them") { screen.sees(crowd.first()) }
    }
    private fun first() = screen.texts().first { it in crowd }

    @Test
    fun aLetterOfTheBarJumpsToItsContactsAndTheButtonBackToTheTop() {
        openCrowd()
        assertFalse(screen.sees(R.string.content_desc_scroll_to_top))
        val bar = screen.placesOf("D").maxBy { it.x }
        screen.touchAt(bar)
        assertEquals("DDD number1", first())
        screen.tap(R.string.content_desc_scroll_to_top)
        assertEquals(crowd.first(), first())
    }

    @Test
    fun theBarShowsTheLetterJumpedTo() {
        openCrowd()
        val bar = ('A'..'F').associateWith { letter -> screen.placesOf("$letter").maxBy { it.x } }
        fun looks() = bar.mapValues { (_, place) -> screen.lookOf(place, 30, 30) }
        screen.touchAt(bar.getValue('A'))
        val atA = looks()
        fun changed() = looks().filter { (letter, look) -> !look.sameAs(atA[letter]) }.keys
        screen.touchAt(bar.getValue('E'))
        assertEquals(setOf('A', 'E'), changed())
        screen.touchAt(bar.getValue('A'))
        assertEquals(emptySet<Char>(), changed())
    }

    @Test
    fun theBarShowsTheLetterTheListIsAt() {
        openCrowd()
        fun onBar(letter: Char) = screen.placesOf("$letter").maxBy { it.x }
        val bar = ('A'..'F').associateWith(::onBar)
        fun looks() = bar.mapValues { (_, place) -> screen.lookOf(place, 30, 30) }
        val atA = looks()
        fun changed() = looks().filter { (letter, look) -> !look.sameAs(atA[letter]) }.keys
        val list = Offset(400f, 1200f)
        repeat(3) { screen.slide(list, list.copy(y = 300f)) }
        val letter = first().first()
        assertTrue("$letter", letter > 'A')
        assertEquals(setOf('A', letter), changed())
        screen.touchAt(bar.getValue('E'))
        assertEquals(setOf('A', 'E'), changed())
        screen.touchAt(bar.getValue('A'))
        assertEquals(emptySet<Char>(), changed())
    }

    private fun add(letter: String, numbers: IntRange) = numbers.forEach { save("$letter$letter$letter number${100 + it}", "06000000$it") }

    @Test
    fun theLetterLitIsTheOneTheListIsAtOnceContactsWereAdded() {
        add("A", 10..11); add("B", 20..39); add("C", 40..59)
        screen.open()
        screen.waitUntil("the list") { screen.sees("AAA number110") }
        val bar = listOf("A", "B", "C").associateWith { letter -> screen.placesOf(letter).maxBy { place -> place.x } }
        fun looks() = bar.mapValues { (_, place) -> screen.lookOf(place, 30, 30) }
        val atA = looks()
        add("A", 60..79)
        screen.waitUntil("those added") { screen.sees("AAA number160") }
        val list = Offset(400f, 1200f)
        screen.slide(list, list.copy(y = 700f))
        val first = screen.texts().first { "number" in it }
        assertTrue(first, first.startsWith("AAA"))
        assertEquals("the list is still at $first", emptySet<String>(), looks().filter { (letter, look) -> !look.sameAs(atA[letter]) }.keys)
    }

    @Test
    fun aFingerSlidOnTheBarGoesThroughTheLetters() {
        openCrowd()
        fun onBar(letter: String) = screen.placesOf(letter).maxBy { it.x }
        screen.slide(onBar("B"), onBar("E"))
        assertEquals("EEE number1", first())
        assertEquals("the letter is not left over the list", 1, screen.placesOf("E").count { it.x > 300 })
    }

    @Test
    fun anotherOrderIsReadFromItsTop() {
        openCrowd()
        screen.touchAt(screen.placesOf("E").maxBy { it.x })
        assertEquals("EEE number1", first())
        screen.tap(R.string.content_desc_show_filters)
        screen.tap(R.string.contact_sort_first_name)
        screen.tap(R.string.contact_sort_last_name)
        screen.back()
        assertTrue("${screen.texts()}", first().endsWith("number1") && first().startsWith("AAA"))
    }

    @Test
    fun oneAddedElsewhereComesByItself() {
        save("Bob Durand")
        open()
        save("Alice Martin")
        screen.waitUntil("she is there") { screen.sees("Alice Martin") }
    }

    @Test
    fun pulledDownItReadsThePhoneAgain() {
        save("Bob Durand")
        open()
        // Changed without the phone telling of it.
        shadowOf(app.contentResolver).getContentObservers(ContactsContract.Contacts.CONTENT_URI).toList().forEach(app.contentResolver::unregisterContentObserver)
        save("Alice Martin")
        screen.settle()
        assertFalse(screen.sees("Alice Martin"))
        val row = screen.placeOf("Bob Durand")
        screen.slide(row, row.copy(y = row.y + 900))
        screen.waitUntil("she is there") { screen.sees("Alice Martin") }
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

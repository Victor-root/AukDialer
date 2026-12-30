package auk.dialer.vroot.view.screen

import android.accounts.Account
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.runtime.saveable.SaverScope
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.contact
import auk.dialer.vroot.testing.isOf
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.read
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The form a contact is made or changed in. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class ContactFormTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var contacts: IContactsRepository

    @Before
    fun setUp() {
        auk.setUpPhone()
        contacts = auk.get()
    }

    private val save get() = app.getString(R.string.action_save)
    private fun only(): Contact = contacts.getContacts().single().let { contacts.getContactById(it.id)!! }

    private fun openEmpty() {
        screen.open(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI))
        assertTrue(screen.sees(R.string.contact_create_title))
    }

    private fun openOn(contact: Contact): String = auk.save(contact).also(::openOnId)
    private fun openOnId(id: String) {
        screen.open(Intent(Intent.ACTION_EDIT, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id.toLong())))
        screen.waitUntil("the form is filled") { screen.sees(auk.contact(id)!!.name.substringBefore(' ')) }
    }

    private fun saveIt() {
        screen.tap(R.string.action_save)
        screen.waitUntil("the form closes") { listOf(R.string.contact_create_title, R.string.contact_edit_title).none { screen.sees(it) } }
    }

    @Test
    fun aNewContactIsSavedWithAllThatWasTyped() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, " Alice ")
        screen.type(R.string.contact_edit_last_name, "Durand")
        screen.type(R.string.contact_edit_nickname, "Lili")
        screen.type(R.string.contact_edit_company, "Acme")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.type(R.string.label_email, "a@example.org")
        screen.type(R.string.label_address, "1 rue de l'Exemple")
        saveIt()
        val saved = only()
        assertEquals("Alice Durand", saved.name)
        assertEquals("Alice" to "Durand", saved.givenName to saved.familyName)
        assertEquals("Lili" to "Acme", saved.nickname to saved.company)
        assertEquals(listOf("0612345678"), saved.phoneNumbers)
        assertEquals(listOf("a@example.org"), saved.emails)
        assertEquals(listOf("1 rue de l'Exemple"), saved.addresses)
        assertFalse(saved.isPrivate)
    }

    @Test
    fun aNameAndANumberAreNeededFirst() {
        openEmpty()
        assertFalse(screen.isEnabled(save))
        screen.type(R.string.contact_edit_first_name, "Alice")
        assertFalse(screen.isEnabled(save))
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        assertTrue(screen.isEnabled(save))
        screen.type(R.string.contact_edit_first_name, "  ")
        assertFalse(screen.isEnabled(save))
    }

    @Test
    fun severalNumbersOfDifferentKinds() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.tap(R.string.contact_edit_add_phone)
        screen.type(R.string.contact_edit_phone_field_label, "0476000001", nth = 1)
        val mobile = Phone.getTypeLabel(app.resources, Phone.TYPE_MOBILE, null).toString()
        val work = Phone.getTypeLabel(app.resources, Phone.TYPE_WORK, null).toString()
        screen.tap(mobile, 1)
        screen.tap(work)
        saveIt()
        assertEquals(listOf("0612345678" to Phone.TYPE_MOBILE, "0476000001" to Phone.TYPE_WORK), only().phones.map { it.number to it.type })
    }

    @Test
    fun anEmptyLineIsNotSaved() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.tap(R.string.contact_edit_add_phone)
        screen.tap(R.string.contact_edit_add_email)
        saveIt()
        assertEquals(1 to 0, only().let { it.phones.size to it.emails.size })
    }

    @Test
    fun anExistingContactKeepsWhatWasNotTouched() {
        val before = Contact(
            id = "", name = "Alice Durand", givenName = "Alice", familyName = "Durand", company = "Acme", notes = "note",
            phones = listOf(PhoneNumberEntry("0612345678", Phone.TYPE_CUSTOM, "Chalet")), events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "1990-03-12"))
        )
        val id = openOn(before)
        contacts.toggleFavorite(id, true)
        contacts.setCustomRingtone(id, "content://ring")
        screen.type(R.string.contact_edit_last_name, "Martin")
        saveIt()
        val after = contacts.getContactById(id)!!
        assertEquals("Alice Martin", after.name)
        assertEquals(before.company to before.notes, after.company to after.notes)
        assertEquals(before.phones, after.phones)
        assertEquals(before.events, after.events)
    }

    @Test
    fun aPictureIsPickedThenTakenOff() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.tap(R.string.contact_photo_choose)
        screen.answer(screen.sent().last(), Activity.RESULT_OK, Intent().setData(picture(Color.RED)))
        saveIt()
        val id = only().id
        assertTrue("the picture itself", read(Uri.parse(only().photoUri)).isOf(Color.RED))

        openOnId(id)
        screen.tap(R.string.contact_photo_remove)
        saveIt()
        assertNull(only().photoUri)
    }

    @Test
    fun addressesAndEmailsAreAsManyAsWantedEachWithItsKind() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        val home = Email.getTypeLabel(app.resources, Email.TYPE_HOME, null).toString()
        val work = Email.getTypeLabel(app.resources, Email.TYPE_WORK, null).toString()
        screen.type(R.string.label_email, "a@example.org")
        screen.tap(R.string.contact_edit_add_email)
        screen.type(R.string.label_email, "b@example.org", nth = 1)
        screen.tap(home, 1)
        screen.tap(work)
        screen.type(R.string.label_address, "1 rue de l'Exemple")
        screen.tap(R.string.contact_edit_add_address)
        screen.type(R.string.label_address, "2 rue de l'Exemple", nth = 1)
        screen.tap(home, 2)
        screen.tap(work)
        saveIt()
        assertEquals(listOf("a@example.org" to Email.TYPE_HOME, "b@example.org" to Email.TYPE_WORK), only().emailEntries.map { it.address to it.type })
        assertEquals(listOf("1 rue de l'Exemple" to Email.TYPE_HOME, "2 rue de l'Exemple" to Email.TYPE_WORK), only().addressEntries.map { it.address to it.type })
    }

    private fun takeOff(line: String) = screen.tapBeside(line, app.getString(R.string.action_delete))

    @Test
    fun whatIsTakenOffIsGoneOnceSaved() {
        openOn(
            Contact(
                id = "", name = "Alice", phoneNumbers = listOf("0612345678", "0476000001"), emails = listOf("a@example.org"),
                addressEntries = listOf(AddressEntry("1 rue de l'Exemple")), events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "1990-03-12")), notes = "note"
            )
        )
        takeOff("06 12 34 56 78".takeIf(screen::sees) ?: "0612345678")
        assertFalse(screen.sees("0612345678"))
        for (line in listOf("a@example.org", "1 rue de l'Exemple", "12 mars 1990")) {
            takeOff(line)
            assertFalse(line, screen.sees(line))
        }
        screen.type("note", "")
        saveIt()
        val left = only()
        assertEquals(listOf("0476000001"), left.phoneNumbers)
        assertTrue("$left", left.emails.isEmpty() && left.addresses.isEmpty() && left.events.isEmpty() && left.notes.isNullOrEmpty())
    }

    @Test
    fun oneOfTwoIsTakenOffAndTheOnlyNumberIsEmptied() {
        openOn(
            Contact(
                id = "", name = "Alice", phoneNumbers = listOf("0612345678"), emails = listOf("a@example.org", "b@example.org"),
                addressEntries = listOf(AddressEntry("1 rue de l'Exemple"), AddressEntry("2 rue de l'Exemple"))
            )
        )
        takeOff("a@example.org")
        assertTrue(screen.sees("b@example.org"))
        screen.scrollTo("1 rue de l'Exemple")
        takeOff("1 rue de l'Exemple")
        assertTrue(screen.sees("2 rue de l'Exemple"))
        saveIt()
        assertEquals(listOf("b@example.org"), only().emails)
        assertEquals(listOf("2 rue de l'Exemple"), only().addresses)

        openOnId(only().id)
        takeOff("06 12 34 56 78".takeIf(screen::sees) ?: "0612345678")
        assertFalse(screen.sees("0612345678"))
        assertTrue("its line stays, to type another", screen.sees(R.string.contact_edit_phone_field_label))
        assertFalse("a contact needs one", screen.isEnabled(save))
    }

    private fun day(number: Int) = screen.texts().first { " $number " in it }

    @Test
    fun datesArePickedOnACalendar() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        val month = YearMonth.now()
        screen.tap(R.string.contact_edit_add_date)
        assertFalse("no day yet", screen.isEnabled(app.getString(R.string.action_done)))
        screen.tap(day(10))
        screen.tap(R.string.action_done)
        screen.tap(R.string.contact_edit_add_date)
        screen.tap(R.string.contact_edit_date_no_year)
        screen.tap(day(11))
        screen.tap(R.string.action_done)
        saveIt()
        assertEquals(
            "the first one a birthday, the next without its year",
            listOf(Event.TYPE_BIRTHDAY to "${month.atDay(10)}", Event.TYPE_OTHER to "-" + "${month.atDay(11)}".drop(4)), only().events.map { it.type to it.date }
        )
    }

    @Test
    fun aDateIsChangedOnTheCalendarItOpensAt() {
        openOn(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), events = listOf(ContactEvent(Event.TYPE_ANNIVERSARY, null, "1990-03-12"))))
        screen.tap("12 mars 1990")
        screen.tap(day(20))
        screen.tap(R.string.action_done)
        assertTrue(screen.sees("20 mars 1990"))
        screen.tap("20 mars 1990")
        screen.tap(day(21))
        screen.tap(R.string.action_cancel)
        saveIt()
        assertEquals(listOf(Event.TYPE_ANNIVERSARY to "1990-03-20"), only().events.map { it.type to it.date })
    }

    private val account = Account("alice@example.org", "com.google")

    @Test
    fun itIsSavedInTheAccountChosen() {
        addAccounts(account)
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.tap(R.string.label_local_memory)
        screen.tap(screen.texts().first { account.name in it })
        saveIt()
        assertEquals(account.name to account.type, only().let { it.accountName to it.accountType })
    }

    @Test
    fun anAccountThePhoneSendsNewContactsToIsTheOneProposed() {
        addAccounts(account)
        auk.contacts.cloudDefaultAccount = account
        openEmpty()
        screen.waitUntil("the account") { screen.tells(account.name) }
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        saveIt()
        assertEquals(account.name, only().accountName)
    }

    @Test
    fun aContactStaysInItsAccount() {
        addAccounts(account)
        openOn(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), accountName = account.name, accountType = account.type))
        screen.type(R.string.contact_edit_last_name, "Durand")
        saveIt()
        assertEquals("Alice Durand" to account.name, only().let { it.name to it.accountName })
    }

    @Test
    fun leavingAfterAChangeAsksFirst() {
        openOn(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678")))
        screen.type(R.string.contact_edit_last_name, "Durand")
        screen.back()
        assertTrue(screen.sees(R.string.contact_discard_title))
        screen.tap(R.string.contact_discard_keep)
        assertTrue(screen.sees("Durand"))
        screen.tap(R.string.action_back)
        screen.tap(R.string.contact_discard_confirm)
        assertFalse(screen.sees(R.string.action_save))
        assertEquals("Alice", only().name)
    }

    @Test
    fun turningThePhoneKeepsWhatWasTyped() {
        addAccounts(account)
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.tap(R.string.label_local_memory)
        screen.tap(screen.texts().first { account.name in it })
        screen.rebuild()
        assertTrue("${screen.texts()}", screen.sees("Alice") && screen.sees("0612345678") && screen.tells(account.name))
        screen.back()
        assertTrue("it is still to be saved", screen.sees(R.string.contact_discard_title))
        screen.rebuild()
        assertTrue("the question stays", screen.sees(R.string.contact_discard_title))
        screen.tap(R.string.contact_discard_keep)
        saveIt()
        assertEquals(Triple("Alice", listOf("0612345678"), account.name), only().let { Triple(it.name, it.phoneNumbers, it.accountName) })
    }

    @Test
    fun aContactBeingChangedIsKeptTooWithTheRestOfIt() {
        val id = auk.save(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), notes = "Sonner deux fois"))
        contacts.toggleFavorite(id, true)
        openOnId(id)
        screen.type(R.string.contact_edit_last_name, "Durand")
        screen.rebuild()
        assertTrue("${screen.texts()}", screen.sees("Durand"))
        saveIt()
        only().let {
            assertEquals("Alice Durand", it.name)
            assertEquals(listOf("0612345678"), it.phoneNumbers)
            assertEquals("Sonner deux fois", it.notes)
            assertTrue("still a favorite", it.isFavorite)
        }
    }

    @Test
    fun allOfTheFormIsPutAsideAndGivenBack() {
        val form = ContactForm(
            "Alice", "Durand", "Ali", "Garage", "Sonner\ndeux fois", "content://picture", account.name, account.type, true,
            listOf(PhoneNumberEntry("0612345678", Phone.TYPE_CUSTOM, "Atelier"), PhoneNumberEntry("")), listOf(EmailEntry("a@example.org", Email.TYPE_WORK)),
            listOf(AddressEntry("1 rue de l'Exemple", 2, "Été")), listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "--06-20"))
        )
        val written = with(ContactForm.Saver) { SaverScope { true }.save(form) }!!
        assertEquals(form, ContactForm.Saver.restore(written))
        assertEquals("written by another version", ContactForm(givenName = "Alice"), ContactForm.Saver.restore("""{"givenName":"Alice","unheard":1}"""))
    }

    @Test
    fun aNameTypedBeforeTheAccountsAreListedIsAskedAboutToo() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        addAccounts(account)
        auk.contacts.cloudDefaultAccount = account
        app.contentResolver.notifyChange(ContactsContract.Contacts.CONTENT_URI, null)
        screen.waitUntil("the account") { screen.tells(account.name) }
        assertTrue(screen.sees("Alice"))
        screen.back()
        assertTrue(screen.sees(R.string.contact_discard_title))
    }

    @Test
    fun leavingWithoutAChangeDoesNotAsk() {
        openOn(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678")))
        screen.back()
        assertFalse(screen.sees(R.string.contact_discard_title))
        assertFalse(screen.sees(R.string.action_save))
    }

    @Test
    fun itCanBeDeletedFromThere() {
        openOn(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678")))
        screen.tap(R.string.action_delete)
        assertTrue(screen.sees(R.string.contact_delete_dialog_title))
        screen.tap(R.string.action_delete)
        screen.waitUntil("it is gone") { contacts.getContacts().isEmpty() }
        assertFalse(screen.sees(R.string.action_save))
    }

    @Test
    fun itCanBeKeptInTheAppAlone() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.tap(R.string.label_local_memory)
        assertTrue(screen.sees(R.string.contact_edit_select_account_title))
        screen.tap(R.string.contact_edit_private_storage)
        saveIt()
        assertTrue(only().isPrivate)
        assertEquals("other apps see nothing of it", emptyList<List<String?>>(), auk.contacts.rows("SELECT _id FROM raw_contacts WHERE deleted = 0"))
    }

    @Test
    fun aRefusalKeepsWhatWasTyped() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        auk.contacts.refused = true
        screen.tap(R.string.action_save)
        screen.waitUntil("it says so") { screen.sees(R.string.contact_save_failed_title) }
        auk.contacts.refused = false
        screen.tap(R.string.action_close)
        assertTrue(screen.sees("Alice"))
        saveIt()
        assertEquals("Alice", only().name)
    }

    @Test
    fun aPhoneThatTakesNoContactOfItsOwnLeadsToTheSettingThatDecides() {
        openEmpty()
        screen.type(R.string.contact_edit_first_name, "Alice")
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        auk.contacts.refusesDeviceStorage = true
        screen.tap(R.string.action_save)
        screen.waitUntil("it says why") { screen.sees(R.string.contact_save_device_refused_message) }
        screen.sent()
        screen.tap(R.string.contact_save_open_settings)
        assertEquals(ContactsContract.Settings.ACTION_SET_DEFAULT_ACCOUNT, screen.sent().single().action)
    }

    @Test
    fun aContactThatNeverHadANumberCanBeSavedWithoutOne() {
        contacts.saveContact(Contact(id = "", name = "Bob", emails = listOf("b@example.org")))
        openOnId(auk.contacts.rows("SELECT contact_id FROM raw_contacts").single().single()!!)
        screen.type("Bob", "Bobby")
        assertTrue(screen.isEnabled(app.getString(R.string.action_save)))
    }
}

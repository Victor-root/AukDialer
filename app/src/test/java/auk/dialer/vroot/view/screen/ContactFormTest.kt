package auk.dialer.vroot.view.screen

import android.content.ContentUris
import android.content.Intent
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.setUpPhone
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

    private fun openOn(contact: Contact): String {
        contacts.saveContact(contact)
        val id = contacts.getContacts().single().id
        screen.open(Intent(Intent.ACTION_EDIT, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id.toLong())))
        screen.waitUntil("the form is filled") { screen.sees(contact.givenName ?: contact.name.substringBefore(' ')) }
        return id
    }

    private fun saveIt() {
        screen.tap(R.string.action_save)
        screen.waitUntil("the form closes") { !screen.sees(R.string.contact_edit_first_name) }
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
        screen.tap(R.string.action_delete, 1)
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
}

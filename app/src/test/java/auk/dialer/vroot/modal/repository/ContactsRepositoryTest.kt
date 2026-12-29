package auk.dialer.vroot.modal.repository

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.ContactSaveResult
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.isOf
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.read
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Contacts of the phone's address book, the private ones being tested in [PrivateContactsTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class ContactsRepositoryTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var repository: IContactsRepository
    private val alice = Contact(
        id = "", name = "Alice Durand", givenName = "Alice", familyName = "Durand", nickname = "Lili", company = "Acme", notes = "note",
        phones = listOf(PhoneNumberEntry("0612345678", Phone.TYPE_MOBILE), PhoneNumberEntry("0476000001", Phone.TYPE_CUSTOM, "Chalet")),
        emailEntries = listOf(EmailEntry("a@example.org", Email.TYPE_WORK)),
        addressEntries = listOf(AddressEntry("1 rue de l'Exemple", StructuredPostal.TYPE_WORK)),
        events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "1990-03-12")),
        accountName = "alice@example.org", accountType = "com.google"
    )

    @Before
    fun setUp() {
        repository = auk.get()
    }

    private fun add(contact: Contact): Contact {
        val before = repository.getContacts().map { it.id }.toSet()
        assertEquals(ContactSaveResult.SAVED, repository.saveContact(contact))
        return repository.getContactById(repository.getContacts().single { it.id !in before }.id)!!
    }

    private fun add(name: String, vararg numbers: String) = add(Contact(id = "", name = name, phoneNumbers = numbers.toList()))
    private fun reload(contact: Contact) = repository.getContactById(contact.id)!!
    private fun edit(contact: Contact): Contact {
        assertEquals(ContactSaveResult.SAVED, repository.saveContact(contact))
        return reload(contact)
    }

    private fun dataRows(kind: String) =
        auk.contacts.rows("SELECT _id, raw_contact_id, data1, data2, data3 FROM data WHERE mimetype LIKE '%/$kind' ORDER BY _id")

    // Reading

    @Test
    fun aNewContactReadsBackWhole() {
        val saved = add(alice)
        assertEquals(
            alice.copy(
                id = saved.id, phoneNumbers = listOf("0612345678", "0476000001"), emails = listOf("a@example.org"), addresses = listOf("1 rue de l'Exemple")
            ),
            saved
        )
    }

    @Test
    fun aContactGivenOnlyBareValuesIsSavedToo() {
        val saved = add(Contact(id = "0", name = "Bob", phoneNumbers = listOf("1234"), emails = listOf("b@example.org"), addresses = listOf("2 rue")))
        assertEquals(listOf(PhoneNumberEntry("1234")), saved.phones)
        assertEquals(listOf(EmailEntry("b@example.org")), saved.emailEntries)
        assertEquals(listOf(AddressEntry("2 rue")), saved.addressEntries)
        assertNull(saved.accountType)
    }

    @Test
    fun theListHoldsWhatItsRowsShow() {
        add("Zoé", "0700000000")
        add(alice.copy(isFavorite = true))
        val (first, second) = repository.getContacts()
        assertEquals("Alice Durand", first.name)
        assertEquals("Zoé", second.name)
        assertEquals("Acme", first.company)
        assertEquals("Lili", first.nickname)
        assertEquals("Durand", first.familyName)
        assertEquals(listOf("0612345678", "0476000001"), first.phoneNumbers)
        assertEquals("com.google" to "alice@example.org", first.accountType to first.accountName)
        assertTrue(first.isFavorite)
        assertFalse(second.isFavorite)
        assertNull(second.company)
        assertNull(second.accountType)
    }

    @Test
    fun theListIsSortedWithoutMindingTheCase() {
        listOf("bob", "Alice", "Zoé", "carole").forEachIndexed { i, name -> add(name, "070000000$i") }
        assertEquals(listOf("Alice", "bob", "carole", "Zoé"), repository.getContacts().map { it.name })
    }

    @Test
    fun aNumberInTwoAccountsIsListedOnce() {
        val first = add("Alice", "0612345678")
        val second = add("Alice", "+33612345678", "0476000001")
        auk.contacts.join(first.id, second.id)
        assertEquals(listOf("0612345678", "0476000001"), repository.getContacts().single().phoneNumbers)
        val whole = reload(first)
        assertEquals(listOf("+33612345678", "0476000001"), whole.phoneNumbers)
        assertEquals(listOf("0612345678", "0476000001"), whole.phones.map { it.number })
    }

    @Test
    fun theNameShownIsThatOfTheAccountAndroidPicked() {
        val first = add(Contact(id = "", name = "Alice Durand", givenName = "Alice", familyName = "Durand", phoneNumbers = listOf("0612345678")))
        val second = add(Contact(id = "", name = "A. Autre", givenName = "A.", familyName = "Autre", phoneNumbers = listOf("0612345678")))
        auk.contacts.join(first.id, second.id)
        reload(first).let {
            assertEquals("Alice Durand", it.name)
            assertEquals("Alice" to "Durand", it.givenName to it.familyName)
        }
    }

    @Test
    fun aContactIsFoundByItsPermanentKeyToo() {
        val saved = add("Alice", "0612345678")
        assertEquals(saved, repository.getContactById("key-${saved.id}"))
        assertNull(repository.getContactById("key-999"))
        assertNull(repository.getContactById("999"))
    }

    @Test
    fun aCallersNumberFindsTheirContact() {
        val saved = add(alice.copy(isFavorite = true, customRingtone = "content://tone", photoUri = picture(Color.RED).toString()))
        val found = repository.getContactByNumber("+33476000001")!!
        assertEquals(saved.id, found.id)
        assertEquals("Alice Durand", found.name)
        assertEquals("Acme", found.company)
        assertEquals(saved.photoUri, found.photoUri)
        assertEquals("content://tone", found.customRingtone)
        assertTrue(found.isFavorite)
        assertEquals(listOf("+33476000001", "0612345678"), found.phoneNumbers)
        assertNull(repository.getContactByNumber("0799999999"))
    }

    @Test
    fun theVoicemailIsItsOwnCaller() {
        PreferenceManager(app).setString(PreferenceManager.KEY_VOICEMAIL_NUMBER, "888")
        val voicemail = repository.getContactByNumber("888")!!
        assertEquals("voicemail", voicemail.id)
        assertEquals("Messagerie vocale", voicemail.name)
        assertEquals("voicemail://icon", voicemail.photoUri)
    }

    @Test
    fun aBackupReadsEveryContactWhole() {
        val saved = add(alice)
        val noNumber = Contact(id = "", name = "Sans numéro", emails = listOf("s@example.org"))
        repository.saveContact(noNumber)
        val all = repository.getDeviceContactsWithDetails()
        assertEquals(listOf("Alice Durand", "Sans numéro"), all.map { it.name })
        assertEquals(saved, all[0])
        assertEquals(listOf("s@example.org"), all[1].emails)
    }

    @Test
    fun withoutAccessNothingCrashes() {
        val saved = add(alice)
        auk.contacts.refused = true
        assertTrue(repository.getContacts().isEmpty())
        assertNull(repository.getContactById(saved.id))
        assertNull(repository.getContactById("key-${saved.id}"))
        assertNull(repository.getContactByNumber("0612345678"))
        assertTrue(repository.getDeviceContactsWithDetails().isEmpty())
        assertEquals(ContactSaveResult.FAILED, repository.saveContact(saved.copy(name = "Autre")))
        assertEquals(ContactSaveResult.FAILED, repository.saveContact(alice))
        repository.toggleFavorite(saved.id, true)
        repository.deleteContacts(listOf(saved.id))
        assertNull(repository.getCloudDefaultAccount())
        auk.contacts.refused = false
        assertEquals(saved, reload(saved))
    }

    // Writing

    @Test
    fun anEditChangesWhatItSaysAndNothingElse() {
        val saved = add(alice.copy(isFavorite = true, customRingtone = "content://tone"))
        val before = auk.contacts.rows("SELECT _id, data1 FROM data ORDER BY _id")
        val edited = edit(saved.copy(nickname = "Ali", notes = null))
        assertEquals(saved.copy(nickname = "Ali", notes = null), edited)
        assertEquals("autre", edit(edited.copy(notes = "autre")).notes)
        val kept = before.filter { (_, value) -> value !in listOf("Lili", "note") }
        assertNull(edit(edited.copy(nickname = null)).nickname)
        assertTrue("the other rows are the same ones", auk.contacts.rows("SELECT _id, data1 FROM data ORDER BY _id").containsAll(kept))
    }

    @Test
    fun savingWithoutAChangeTouchesNoRow() {
        val saved = add(alice)
        val before = auk.contacts.rows("SELECT * FROM data ORDER BY _id")
        edit(saved)
        assertEquals(before, auk.contacts.rows("SELECT * FROM data ORDER BY _id"))
        assertEquals("the name alone is written again", 1, auk.contacts.batches.last())
    }

    @Test
    fun aNameIsRenamedInOnePieceOrInParts() {
        val saved = add(alice)
        val parts = edit(saved.copy(name = "Alicia Dupont", givenName = "Alicia", familyName = "Dupont"))
        assertEquals("Alicia Dupont", parts.name)
        val whole = edit(parts.copy(name = "Alicia Marie Dupont", givenName = null, familyName = null))
        assertEquals("Alicia Marie Dupont", whole.name)
        assertEquals("Alicia Marie" to "Dupont", whole.givenName to whole.familyName)
    }

    @Test
    fun aContactWithoutANameGetsOne() {
        val saved = add("Alice", "0612345678")
        auk.contacts.delete(Uri.parse("content://com.android.contacts/data"), "mimetype LIKE '%/name'", null)
        assertEquals("Inconnu", repository.getContacts().single().name)
        assertEquals("Alicia Dupont", edit(saved.copy(name = "Alicia Dupont", givenName = "Alicia", familyName = "Dupont")).name)
        assertEquals(1, dataRows("name").size)
    }

    @Test
    fun aRenameGoesToTheAccountWhoseNameShows() {
        val first = add(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678")))
        val second = add(Contact(id = "", name = "Lili", phoneNumbers = listOf("0476000001")))
        auk.contacts.join(second.id, first.id)
        assertEquals("Lili", reload(second).name)
        edit(reload(second).copy(name = "Liliane", givenName = null, familyName = null))
        assertEquals(listOf("Alice", "Liliane"), dataRows("name").map { it[2] })
    }

    @Test
    fun aNumberChangesItsKindOnItsOwnRow() {
        val saved = add(alice)
        val before = dataRows("phone_v2")
        val phones = listOf(PhoneNumberEntry("0612345678", Phone.TYPE_WORK), PhoneNumberEntry("0476000001", Phone.TYPE_CUSTOM, "Bureau"))
        assertEquals(phones, edit(saved.copy(phones = phones)).phones)
        assertEquals(before.map { it[0] }, dataRows("phone_v2").map { it[0] })
    }

    @Test
    fun aNumberWrittenAnotherWayIsTheSameRow() {
        val saved = add(alice)
        val before = dataRows("phone_v2")
        val edited = edit(saved.copy(phones = listOf(PhoneNumberEntry("+33612345678", Phone.TYPE_MOBILE), saved.phones[1])))
        assertEquals(listOf("+33612345678", "0476000001"), edited.phones.map { it.number })
        assertEquals(before.map { it[0] }, dataRows("phone_v2").map { it[0] })
    }

    @Test
    fun aNumberAddedOrRemovedLeavesTheOthersTheirRow() {
        val saved = add(alice)
        val kept = dataRows("phone_v2")[1]
        val edited = edit(saved.copy(phones = listOf(saved.phones[1], PhoneNumberEntry("0799999999", Phone.TYPE_HOME))))
        assertEquals(listOf("0476000001", "0799999999"), edited.phoneNumbers)
        assertEquals(kept, dataRows("phone_v2")[0])
        assertEquals(2, dataRows("phone_v2").size)
    }

    @Test
    fun aNumberInTwoAccountsChangesInBoth() {
        val first = add("Alice", "0612345678")
        val second = add("Alice", "+33612345678")
        auk.contacts.join(first.id, second.id)
        val whole = reload(first)
        edit(whole.copy(phones = listOf(PhoneNumberEntry("0612345678", Phone.TYPE_HOME))))
        assertEquals(listOf("0612345678", "+33612345678"), dataRows("phone_v2").map { it[2] })
        assertEquals(listOf("1", "1"), dataRows("phone_v2").map { it[3] })
        edit(reload(first).copy(phones = emptyList(), phoneNumbers = emptyList()))
        assertTrue("removed from both", dataRows("phone_v2").isEmpty())
    }

    @Test
    fun emailsAddressesAndDatesFollowTheEdit() {
        val saved = add(alice)
        val edited = saved.copy(
            emailEntries = listOf(EmailEntry("b@example.org", Email.TYPE_HOME)),
            addressEntries = listOf(AddressEntry("1 rue de l'Exemple", StructuredPostal.TYPE_HOME), AddressEntry("Ailleurs", StructuredPostal.TYPE_OTHER)),
            events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "19900312"), ContactEvent(Event.TYPE_CUSTOM, "Fête", "--06-21"))
        )
        val birthday = dataRows("contact_event").single()[0]
        val result = edit(edited)
        assertEquals(edited.emailEntries, result.emailEntries)
        assertEquals(edited.addressEntries, result.addressEntries)
        assertEquals(edited.events, result.events)
        assertEquals("the same day keeps its row", birthday, dataRows("contact_event")[0][0])
    }

    @Test
    fun aCompanyChangesWithoutLosingTheJobBesideIt() {
        val saved = add(alice)
        auk.contacts.update(
            Uri.parse("content://com.android.contacts/data"),
            android.content.ContentValues().apply { put("data4", "Directrice") }, "mimetype LIKE '%/organization'", null
        )
        assertEquals("Autre", edit(saved.copy(company = "Autre")).company)
        assertEquals(listOf(listOf("Autre", "Directrice")), auk.contacts.rows("SELECT data1, data4 FROM data WHERE mimetype LIKE '%/organization'"))
    }

    @Test
    fun aCompanyIsAddedToAContactWithoutOne() {
        val saved = add("Alice", "0612345678")
        assertEquals("Acme", edit(saved.copy(company = "Acme")).company)
        assertNull(edit(reload(saved).copy(company = null)).company)
    }

    @Test
    fun aContactMovesToAnotherAccount() {
        val saved = add(alice)
        val moved = edit(saved.copy(accountName = null, accountType = null))
        assertNull(moved.accountName)
        assertEquals(saved.phones, moved.phones)
    }

    @Test
    @Config(shadows = [SamsungStorage::class])
    fun whatTheMakerFilesAsAnAccountOfThePhoneIsTheLocalMemory() {
        val saved = add(alice.copy(accountName = SamsungStorage.TYPE, accountType = SamsungStorage.TYPE))
        assertNull(saved.accountType)
        assertNull(repository.getContacts().single().accountName)
        addAccounts(android.accounts.Account(SamsungStorage.TYPE, SamsungStorage.TYPE))
        assertEquals(emptyList<Any>(), repository.getAvailableAccounts())
    }

    @Test
    @Config(shadows = [SamsungStorage::class])
    fun aContactMovesToTheLocalMemoryUnderTheAccountTheMakerGivesIt() {
        fun filedUnder() = auk.contacts.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf("account_type", "account_name"), null, null, null)!!
            .use { rows -> generateSequence { if (rows.moveToNext()) rows.getString(0) to rows.getString(1) else null }.toList() }
        val saved = add(alice)
        val other = add(alice)
        edit(saved.copy(accountName = null, accountType = null))
        assertTrue(repository.moveContacts(listOf(other.id), null, null))
        assertEquals(List(2) { SamsungStorage.TYPE to SamsungStorage.TYPE }, filedUnder())
    }

    /** A phone whose maker gives the contacts kept on it an account of its own. */
    @Implements(ContactsContract.RawContacts::class)
    object SamsungStorage {
        const val TYPE = "vnd.sec.contact.phone"
        @JvmStatic @Implementation fun getLocalAccountType(@Suppress("UNUSED_PARAMETER") context: Context) = TYPE
        @JvmStatic @Implementation fun getLocalAccountName(@Suppress("UNUSED_PARAMETER") context: Context) = TYPE
    }

    @Test
    fun aPhotoIsSetReplacedAndRemoved() {
        val saved = add(alice.copy(photoUri = picture(Color.RED).toString()))
        assertTrue(read(Uri.parse(saved.photoUri)).isOf(Color.RED))
        assertEquals(saved.photoUri, repository.getContacts().single().photoUri)

        val blue = edit(saved.copy(photoUri = picture(Color.BLUE).toString()))
        assertTrue(read(Uri.parse(blue.photoUri)).isOf(Color.BLUE))
        assertEquals(1, dataRows("photo").size)
        assertEquals(blue.photoUri, edit(blue.copy(notes = "autre")).photoUri)

        assertNull(edit(blue.copy(photoUri = null)).photoUri)
        assertTrue(dataRows("photo").isEmpty())
    }

    @Test
    fun aPhotoThatCannotBeReadLeavesTheOldOne() {
        val saved = add(alice.copy(photoUri = picture(Color.RED).toString()))
        assertEquals(saved.photoUri, edit(saved.copy(photoUri = "file:///nowhere.png")).photoUri)
    }

    @Test
    fun aHugePhotoIsBroughtDownToSize() {
        val saved = add(alice.copy(photoUri = picture(Color.RED, 3000, 1500).toString()))
        read(Uri.parse(saved.photoUri)).let { assertEquals(720 to 360, it.width to it.height) }
    }

    @Test
    fun editingAContactGoneMeanwhileFails() {
        val saved = add(alice)
        repository.deleteContact(saved.id)
        assertEquals(ContactSaveResult.FAILED, repository.saveContact(saved.copy(name = "Autre")))
        assertTrue(repository.getContacts().isEmpty())
    }

    @Test
    fun aPhoneThatTakesNoLocalContactSaysSo() {
        auk.contacts.refusesDeviceStorage = true
        assertEquals(ContactSaveResult.DEVICE_STORAGE_REFUSED, repository.saveContact(alice.copy(accountName = null, accountType = null)))
        assertEquals(ContactSaveResult.SAVED, repository.saveContact(alice))
    }

    @Test
    fun aFavouriteAndARingtoneAreSetOnTheContact() {
        val saved = add(alice)
        repository.toggleFavorite(saved.id, true)
        assertTrue(reload(saved).isFavorite)
        repository.toggleFavorite(saved.id, false)
        assertFalse(reload(saved).isFavorite)
        repository.setCustomRingtone(saved.id, "content://tone")
        assertEquals("content://tone", reload(saved).customRingtone)
        repository.setCustomRingtone(saved.id, null)
        assertNull(reload(saved).customRingtone)
    }

    @Test
    fun contactsAreDeletedAloneOrTogether() {
        val contacts = (1..4).map { add("Contact $it", "070000000$it") }
        repository.deleteContact(contacts[0].id)
        assertEquals(3, repository.getContacts().size)
        repository.deleteContacts(listOf(contacts[1].id, contacts[3].id))
        assertEquals(listOf("Contact 3"), repository.getContacts().map { it.name })
        assertNull(repository.getContactByNumber("0700000001"))
    }

    @Test
    fun aLongSelectionIsSentInBatchesTheSystemTakes() {
        val ids = (1..900).map { "$it" }
        repository.deleteContacts(ids)
        assertEquals(listOf(400, 400, 100), auk.contacts.batches)
    }

    @Test
    fun aSelectionMovesToAnAccount() {
        val contacts = listOf(add("Alice", "0700000001"), add("Bob", "0700000002"), add("Carole", "0700000003"))
        assertTrue(repository.moveContacts(listOf(contacts[0].id, contacts[2].id, "999"), "alice@example.org", "com.google"))
        assertEquals(listOf("com.google", null, "com.google"), repository.getContacts().map { it.accountType })
        assertEquals(listOf("alice@example.org", null, "alice@example.org"), repository.getContacts().map { it.accountName })
    }

    @Test
    fun spacesAreTakenOutOfEveryNumber() {
        val spaced = add(alice.copy(phones = listOf(PhoneNumberEntry("06 12 34 56 78", Phone.TYPE_WORK, null), PhoneNumberEntry("0476000001"))))
        add("Bob", "0700000000")
        val progress = mutableListOf<Pair<Int, Int>>()
        repository.formatAllPhoneNumbers { current, total -> progress += current to total }
        assertEquals(listOf(PhoneNumberEntry("0612345678", Phone.TYPE_WORK), PhoneNumberEntry("0476000001")), reload(spaced).phones)
        assertEquals(listOf(1 to 2, 2 to 2), progress)
        repository.formatAllPhoneNumbers()
        assertEquals(listOf("0612345678", "0476000001"), reload(spaced).phoneNumbers)
    }

    @Test
    fun theSystemsDefaultAccountIsKnownFromAndroid16() {
        assertNull(repository.getCloudDefaultAccount())
        val account = android.accounts.Account("alice@example.org", "com.google")
        auk.contacts.cloudDefaultAccount = account
        assertEquals(account, repository.getCloudDefaultAccount())
    }

    @Test
    @Config(sdk = [35])
    fun noDefaultAccountIsAskedForBeforeAndroid16() {
        auk.contacts.cloudDefaultAccount = android.accounts.Account("alice@example.org", "com.google")
        assertNull(repository.getCloudDefaultAccount())
    }
}

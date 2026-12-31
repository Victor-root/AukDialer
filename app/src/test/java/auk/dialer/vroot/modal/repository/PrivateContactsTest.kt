package auk.dialer.vroot.modal.repository

import auk.dialer.vroot.modal.data.IncomingRule
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import android.content.pm.Signature
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Color
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.Xml
import androidx.core.os.bundleOf
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactSaveResult
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.modal.db.PrivateContactDao
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.isOf
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.read
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager
import java.io.File
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class PrivateContactsTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var repository: IContactsRepository
    private lateinit var prefs: PreferenceManager
    private val google = Account("alice@example.org", "com.google")
    private val messenger = Account("compte", "org.example.messenger")
    private val photosKept get() = File(app.filesDir, "private_photos").listFiles().orEmpty().toList()

    @Before
    fun setUp() {
        repository = auk.get()
        prefs = PreferenceManager(app)
    }

    private fun addPublic(name: String = "Alice", number: String = "0612345678", account: Account? = null): Contact {
        val contact = Contact(id = "", name = name, phoneNumbers = listOf(number), accountName = account?.name, accountType = account?.type, notes = "note")
        assertEquals(ContactSaveResult.SAVED, repository.saveContact(contact))
        return repository.getContactById(repository.getContacts().single { it.name == name }.id)!!
    }

    private fun addPrivate(name: String = "Alice", number: String = "0612345678", photo: Uri? = null): Contact {
        val contact = Contact(id = "0", name = name, phoneNumbers = listOf(number), isPrivate = true, photoUri = photo?.toString())
        assertEquals(ContactSaveResult.SAVED, repository.saveContact(contact))
        return repository.getContactById(repository.getContacts().single { it.name == name }.id)!!
    }

    @Test
    fun aPrivateContactNeverReachesThePhonesAddressBook() {
        val saved = addPrivate()
        assertTrue(saved.isPrivate && saved.id.startsWith("p"))
        assertTrue(auk.contacts.rows("SELECT * FROM raw_contacts").isEmpty())
        assertEquals(listOf("Alice"), repository.getContacts().map { it.name })
        assertTrue(repository.getContacts(includePrivate = false).isEmpty())
        assertTrue(repository.getDeviceContactsWithDetails().isEmpty())
        assertEquals(saved.id, repository.getContactByNumber("+33612345678")?.id)
    }

    @Test
    fun aHiddenContactIsAnUnknownCaller() {
        val saved = addPrivate()
        repository.setContactsHidden(listOf(saved.id, "12", "pX"), true)
        assertNull(repository.getContactByNumber("0612345678"))
        assertTrue(repository.getContacts().single().isHidden)
        assertTrue(repository.getContactById(saved.id)!!.isHidden)
        repository.setContactsHidden(listOf(saved.id), false)
        assertEquals("Alice", repository.getContactByNumber("0612345678")?.name)
    }

    @Test
    fun aHiddenContactIsNotGivenAwayByItsCopyInTheAddressBook() {
        addPublic("Copie")
        repository.setContactsHidden(listOf(addPrivate().id), true)
        assertNull(repository.getContactByNumber("0612345678"))
    }

    @Test
    fun editingAHiddenContactKeepsItHidden() {
        val saved = addPrivate()
        repository.setContactsHidden(listOf(saved.id), true)
        repository.saveContact(saved.copy(name = "Alicia", isHidden = false))
        repository.getContactById(saved.id)!!.let { assertEquals("Alicia" to true, it.name to it.isHidden) }
    }

    @Test
    fun aFavouriteARingtoneAndNumbersChangeOnAPrivateContact() {
        val saved = addPrivate(number = "06 12 34 56 78")
        repository.toggleFavorite(saved.id, true)
        repository.setCustomRingtone(saved.id, "content://tone")
        repository.formatAllPhoneNumbers()
        repository.getContactById(saved.id)!!.let {
            assertTrue(it.isFavorite)
            assertEquals("content://tone", it.customRingtone)
            assertEquals(listOf("0612345678"), it.phoneNumbers)
        }
        for (unknown in listOf("p999", "pX")) {
            repository.toggleFavorite(unknown, true)
            repository.setCustomRingtone(unknown, "x")
            repository.deleteContact(unknown)
            assertNull(repository.getContactById(unknown))
        }
        assertEquals(1, repository.getContacts().size)
    }

    // Photos

    @Test
    fun aPrivatePhotoIsKeptInTheAppAndGoesWithItsContact() {
        val saved = addPrivate(photo = picture(Color.RED))
        assertEquals(listOf(Uri.parse(saved.photoUri).path), photosKept.map { it.path })
        assertTrue(read(Uri.parse(saved.photoUri)).isOf(Color.RED))

        repository.saveContact(saved.copy(nickname = "Lili"))
        assertEquals("the same file", saved.photoUri, repository.getContactById(saved.id)!!.photoUri)
        assertEquals(1, photosKept.size)

        repository.saveContact(saved.copy(photoUri = picture(Color.BLUE).toString()))
        val blue = repository.getContactById(saved.id)!!
        assertTrue(read(Uri.parse(blue.photoUri)).isOf(Color.BLUE))
        assertEquals("the old one is erased", 1, photosKept.size)

        repository.deleteContact(saved.id)
        assertTrue(photosKept.isEmpty())
    }

    @Test
    fun aPhotoThatCannotBeCopiedIsKeptByItsAddress() {
        assertEquals("file:///nowhere/1.png", addPrivate(photo = Uri.parse("file:///nowhere/1.png")).photoUri)
    }

    @Test
    fun deletingAContactNeverErasesAPhotoThatIsNotTheApps() {
        val outside = File(app.filesDir, "elsewhere.png").apply { writeText("not a picture") }
        val saved = addPrivate(photo = Uri.fromFile(outside))
        assertEquals(Uri.fromFile(outside).toString(), saved.photoUri)
        repository.deleteContacts(listOf(saved.id))
        assertTrue(outside.exists())
    }

    // From one side to the other

    @Test
    fun makingAContactPrivateMovesItWhole() {
        val public = addPublic(account = google)
        repository.toggleFavorite(public.id, true)
        repository.makeContactPrivate(public.id)
        val moved = repository.getContactById(repository.getContacts().single().id)!!
        assertTrue(moved.isPrivate && moved.isFavorite)
        assertEquals("Alice" to "note", moved.name to moved.notes)
        assertEquals(public.phoneNumbers, moved.phoneNumbers)
        assertTrue(repository.getContacts(includePrivate = false).isEmpty())
        repository.makeContactPrivate("999")
        repository.makeContactPrivate(moved.id)
        assertEquals(1, repository.getContacts().size)
    }

    @Test
    fun aPrivateContactGoesBackToTheAccountItCameFrom() {
        addAccounts(google)
        repository.makeContactPrivate(addPublic(account = google).id)
        val moved = repository.getContacts().single()
        assertEquals(google, repository.getHomeAccount(moved.id))
        assertTrue(repository.makeContactPublic(moved.id))
        repository.getContacts().single().let {
            assertFalse(it.isPrivate)
            assertEquals(google.type to google.name, it.accountType to it.accountName)
        }
        assertTrue(auk.get<PrivateContactDao>().getAll().isEmpty())
    }

    @Test
    fun theHomeAccountIsRememberedThroughEdits() {
        addAccounts(google)
        repository.makeContactPrivate(addPublic(account = google).id)
        val moved = repository.getContacts().single()
        repository.saveContact(moved.copy(name = "Alicia"))
        assertEquals(google, repository.getHomeAccount(moved.id))
    }

    @Test
    fun withoutItsAccountAPrivateContactGoesWhereNewOnesGo() {
        val private = addPrivate()
        assertNull(repository.getHomeAccount(private.id))
        auk.contacts.cloudDefaultAccount = google
        assertTrue(repository.makeContactPublic(private.id))
        assertEquals(google.name, repository.getContacts().single().accountName)

        auk.contacts.cloudDefaultAccount = null
        assertTrue(repository.makeContactPublic(addPrivate("Bob").id))
        assertNull(repository.getContacts().single { it.name == "Bob" }.accountName)
        assertTrue("nothing to do", repository.makeContactPublic(repository.getContacts().first().id))
        assertNull(repository.getHomeAccount(repository.getContacts().first().id))
    }

    @Test
    fun aContactThatCannotBeMadePublicStaysPrivate() {
        val private = addPrivate()
        auk.contacts.refusesDeviceStorage = true
        assertFalse(repository.makeContactPublic(private.id))
        assertEquals(private, repository.getContactById(private.id))
        auk.contacts.refused = true
        assertFalse(repository.moveContacts(listOf(private.id), google.name, google.type))
        assertEquals(private, repository.getContactById(private.id))
    }

    @Test
    fun savingAContactOnTheOtherSideMovesIt() {
        val public = addPublic()
        repository.saveContact(public.copy(isPrivate = true, name = "Alicia"))
        val private = repository.getContacts().single()
        assertTrue(private.isPrivate)
        assertEquals("Alicia", private.name)
        repository.saveContact(repository.getContactById(private.id)!!.copy(isPrivate = false))
        assertFalse(repository.getContacts().single().isPrivate)
    }

    @Test
    fun aSelectionOfBothKindsMovesToOneAccount() {
        addPublic("Alice")
        addPrivate("Bob", "0700000000")
        assertTrue(repository.moveContacts(repository.getContacts().map { it.id } + "p999", google.name, google.type))
        val contacts = repository.getContacts()
        assertEquals(listOf("Alice", "Bob"), contacts.map { it.name })
        assertTrue(contacts.all { it.accountName == google.name && !it.isPrivate })
    }

    @Test
    fun theSimTheRuleAndTheCallBackgroundFollowAContactThatMoves() = runBlocking {
        val public = addPublic()
        prefs.setContactSim(public.id, "two")
        repository.setIncomingRule(public.id, IncomingRule.HangUp)
        CallBackgroundStore.save(app, public.id, public.phoneNumbers, picture(Color.RED))
        val background = CallBackgroundStore.peek(app, public.id, emptyList())
        repository.makeContactPrivate(public.id)
        val private = repository.getContacts().single()
        assertNotEquals(public.id, private.id)
        assertEquals("two", prefs.getContactSim(private.id))
        assertNull(prefs.getContactSim(public.id))
        assertEquals(IncomingRule.HangUp, repository.getIncomingRule(private.id))
        assertNull(prefs.getIncomingRule(public.id))
        assertEquals(background, CallBackgroundStore.peek(app, private.id, emptyList()))
        assertNull(prefs.getContactBackground(public.id))
    }

    @Test
    fun deletingAContactForgetsItsCallBackground() = runBlocking {
        val contacts = listOf(addPublic(), addPublic("Bob", "0700000000"), addPrivate("Carole", "0711111111"))
        contacts.forEach { CallBackgroundStore.save(app, it.id, it.phoneNumbers, picture(Color.RED)) }
        repository.deleteContact(contacts[0].id)
        repository.deleteContacts(contacts.drop(1).map { it.id })
        contacts.forEach { assertNull(it.name, CallBackgroundStore.peek(app, it.id, it.phoneNumbers)) }
    }

    // Accounts

    @Test
    fun theAccountsListedAreThoseThatHoldContacts() {
        addAccounts(google)
        shadowOf(AccountManager.get(app)).addAccount(Account("mail", "org.example.mail"))
        assertEquals(listOf(google), repository.getAvailableAccounts())
        addPublic(account = Account("mail", "org.example.mail"))
        assertEquals("one that has contacts already", 2, repository.getAvailableAccounts().size)
    }

    @Test
    fun anAccountWhoseContactsAreNotSyncedIsLeftOutWhileOthersAre() {
        addAccounts(google, messenger)
        ContentResolver.setIsSyncable(messenger, ContactsContract.AUTHORITY, 0)
        assertEquals(listOf(google), repository.getAvailableAccounts())
        ContentResolver.setIsSyncable(google, ContactsContract.AUTHORITY, 0)
        assertEquals("none is known to hold contacts: all are offered", listOf(google, messenger), repository.getAvailableAccounts())
    }

    @Test
    fun aMessagingAppsAccountTakesNoContact() {
        addAccounts(google, messenger)
        assertEquals(listOf(google, messenger), repository.getAvailableAccounts())
        assertEquals(listOf(google), repository.getWritableAccounts())
    }

    /** The app behind [account] syncs contacts and describes them with [structure]. */
    private fun declareContacts(account: Account, structure: String) {
        val owner = ComponentName("pkg.${account.type}", "ContactsSync")
        shadowOf(app.packageManager).addOrUpdateService(ServiceInfo().apply {
            packageName = owner.packageName
            name = owner.className
            applicationInfo = ApplicationInfo().apply { packageName = owner.packageName }
            metaData = bundleOf("android.provider.CONTACTS_STRUCTURE" to 1)
        })
        shadowOf(app.packageManager).addIntentFilterForService(owner, IntentFilter("android.content.SyncAdapter"))
        ShadowPackageManager.resources[owner.packageName] = object : Resources(app.assets, app.resources.displayMetrics, app.resources.configuration) {
            override fun getXml(id: Int): XmlResourceParser {
                val parser = Xml.newPullParser().apply { setInput(structure.reader()) }
                return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(XmlResourceParser::class.java)) { _, method, arguments ->
                    if (method.name == "close") null else method.invoke(parser, *arguments.orEmpty())
                } as XmlResourceParser
            }
        }
    }

    @Test
    fun anAccountTakesContactsWhenItsAppSaysHowToEditThem() {
        addAccounts(google, messenger)
        declareContacts(messenger, "<ContactsAccountType><ContactsDataKind/></ContactsAccountType>")
        assertEquals("it only says how to show them", listOf(google), repository.getWritableAccounts())
        declareContacts(messenger, "<ContactsAccountType><EditSchema/></ContactsAccountType>")
        assertEquals(listOf(google, messenger), repository.getWritableAccounts())
    }

    @Test
    fun anAccountOfThePhonesOwnMakerTakesContacts() {
        addAccounts(google, messenger)
        fun sign(signed: String, key: String) = shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = signed
            signatures = arrayOf(Signature(key))
        })
        sign("android", "abcd")
        sign("pkg.${messenger.type}", "abce")
        assertEquals(listOf(google), repository.getWritableAccounts())
        sign("pkg.${messenger.type}", "abcd")
        assertEquals(listOf(google, messenger), repository.getWritableAccounts())
    }

    // To a file and back

    @Test
    fun privateContactsGoToAFileAndComeBack() {
        val file = Uri.fromFile(File(app.cacheDir, "contacts.vcf"))
        addPrivate("Alice", "0612345678")
        addPrivate("Bob", "0700000000")
        addPublic("Public", "0700000001")
        File(file.path!!).createNewFile()
        repository.exportPrivateContacts(file)
        repository.deleteContacts(repository.getContacts().map { it.id })
        assertTrue(repository.getContacts().isEmpty())
        repository.importPrivateContacts(file)
        val back = repository.getContacts()
        assertEquals(listOf("Alice", "Bob"), back.map { it.name })
        assertTrue(back.all { it.isPrivate })
        assertEquals(listOf("0612345678"), back[0].phoneNumbers)
    }

    @Test
    fun aFileFromAnotherAppIsImportedWithAllItSays() {
        val file = File(app.cacheDir, "other.vcf")
        file.writeText(
            "BEGIN:VCARD\nFN:Alice\nNICKNAME:Lili\nORG:Acme\nTEL:1\nEMAIL:a@example.org\nADR;TYPE=WORK:;;1 rue;;;;\nBDAY:1990-03-12\nEND:VCARD\nBEGIN:VCARD\nTEL:2\nEND:VCARD\n"
        )
        repository.importPrivateContacts(Uri.fromFile(file))
        val contacts = repository.getContacts()
        assertEquals("one without a name goes by its number", listOf("2", "Alice"), contacts.map { it.name })
        contacts[1].let {
            assertEquals("Lili" to "Acme", it.nickname to it.company)
            assertEquals(listOf("a@example.org"), it.emails)
            assertEquals("1 rue" to 2, it.addressEntries.single().address to it.addressEntries.single().type)
            assertEquals("1990-03-12", it.events.single().date)
        }
        assertEquals(listOf(PhoneNumberEntry("1", Phone.TYPE_MOBILE)), contacts[1].phones)
    }

    @Test
    fun aFileThatCannotBeReadChangesNothing() {
        repository.importPrivateContacts(Uri.parse("file:///nowhere.vcf"))
        repository.exportPrivateContacts(Uri.parse("file:///nowhere/contacts.vcf"))
        assertTrue(repository.getContacts().isEmpty())
    }
}

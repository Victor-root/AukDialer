package auk.dialer.vroot.controller

import android.accounts.Account
import android.accounts.AccountManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.lifecycle.ViewModelStore
import auk.dialer.vroot.controller.util.ContactStorage
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactSaveResult
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.SlowReading
import auk.dialer.vroot.testing.app
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class ContactsViewModelTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var model: ContactsViewModel
    private lateinit var repository: IContactsRepository
    private lateinit var prefs: PreferenceManager
    private val screen = CoroutineScope(Dispatchers.Main.immediate + Job())
    private val google = Account("a@example.org", "com.google")
    private val work = Account("a@example.org", "com.example.work")
    private var failures = 0

    @Before
    fun setUp() {
        repository = auk.get()
        prefs = auk.get()
        add("Zoé Martin", "0600000001")
        add("Élan Durand", "0600000002", account = google)
        add("bob", "0600000003", account = work)
        add("3M", "0600000004")
        add("Privée Personne", "0600000005", private = true)
        add("Cachée Personne", "0600000006", private = true, hidden = true)
        model = auk.model()
        // A screen that watches, as the contacts tab does.
        screen.launch { model.filteredContacts.collect {} }
        screen.launch { model.groupedContacts.collect {} }
        screen.launch { model.moveFailed.collect { failures++ } }
        model.fetchContacts()
        auk.waitUntil("the contacts") { !model.isLoading.value }
    }

    @After
    fun tearDown() = screen.cancel()

    private fun add(name: String, number: String, account: Account? = null, private: Boolean = false, hidden: Boolean = false) {
        repository.saveContact(Contact(id = "", name = name, phoneNumbers = listOf(number), accountName = account?.name, accountType = account?.type, isPrivate = private))
        if (hidden) repository.setContactsHidden(listOf(idOf(name)), true)
    }

    private fun idOf(name: String) = repository.getContacts().single { it.name == name }.id
    private fun shown() = model.filteredContacts.value.map { it.name }
    private fun waitForList(vararg names: String) = auk.waitUntil("the list ${names.toList()}, shown: ${shown()}") { shown() == names.toList() }

    @Test
    fun everyListLeavesTheHiddenContactsOut() {
        waitForList("3M", "bob", "Élan Durand", "Privée Personne", "Zoé Martin")
        assertFalse(model.allContacts.value.any { it.isHidden })
        assertEquals(setOf("Privée Personne", "Cachée Personne"), model.privateContacts.value.map { it.name }.toSet())
        auk.waitUntil("the search") { model.searchableContacts.value.size == 5 }
        runBlocking {
            val numbers = mutableListOf<Set<String>>()
            val job = screen.launch { model.hiddenNumbers.collect { numbers += it } }
            auk.waitUntil("the hidden numbers") { numbers.isNotEmpty() }
            assertEquals(listOf(setOf("0600000006")), numbers)
            job.cancel()
        }
    }

    @Test
    fun theListSortsByNameOrByLastNameAndRemembersIt() {
        model.setSortOrder(1)
        waitForList("3M", "bob", "Élan Durand", "Zoé Martin", "Privée Personne")
        assertEquals(1, auk.model<ContactsViewModel>().sortOrder.value)
        model.setDisplayOrder(1)
        assertEquals(1, model.displayOrder.value)
        assertEquals(1, auk.model<ContactsViewModel>().displayOrder.value)
    }

    @Test
    fun theListIsCutByInitialWithTheHashLast() {
        auk.waitUntil("the groups") { model.groupedContacts.value.isNotEmpty() }
        assertEquals(listOf('B', 'E', 'P', 'Z', '#'), model.groupedContacts.value.keys.toList())
        model.setSortOrder(1)
        auk.waitUntil("the groups by last name") { model.groupedContacts.value.keys.toList() == listOf('B', 'D', 'M', 'P', '#') }
    }

    @Test
    fun aFilterShowsOneKindOfContactsAtATime() {
        model.setShowPrivateOnly(true)
        waitForList("Privée Personne")
        model.setShowLocalOnly(true)
        waitForList("3M", "Zoé Martin")
        assertFalse(model.showPrivateOnly.value)
        model.selectAccount(google)
        waitForList("Élan Durand")
        assertFalse(model.showLocalOnly.value)
        model.selectAccount(work)
        waitForList("bob")
        model.setShowPrivateOnly(true)
        waitForList("Privée Personne")
        assertNull(model.selectedAccount.value)
        model.selectAccount(google)
        assertFalse(model.showPrivateOnly.value)
        model.setShowLocalOnly(true)
        model.setShowPrivateOnly(true)
        assertFalse(model.showLocalOnly.value)
        model.setShowLocalOnly(false)
        model.selectAccount(google)
        model.setShowLocalOnly(true)
        assertNull(model.selectedAccount.value)
        model.setShowLocalOnly(false)
        model.selectAccount(null)
        waitForList("3M", "bob", "Élan Durand", "Privée Personne", "Zoé Martin")
    }

    @Test
    fun onlyTheAccountsChosenShowWithThePrivateContacts() {
        model.setVisibleAccounts(setOf(ContactStorage.of(google)))
        waitForList("Élan Durand", "Privée Personne")
        model.setVisibleAccounts(setOf("local|local", ContactStorage.of(work)))
        waitForList("3M", "bob", "Privée Personne", "Zoé Martin")
        assertEquals(setOf("local|local", ContactStorage.of(work)), prefs.getVisibleAccounts())
        model.setVisibleAccounts(emptySet())
        waitForList("Privée Personne")
        model.setVisibleAccounts(null)
        waitForList("3M", "bob", "Élan Durand", "Privée Personne", "Zoé Martin")
        assertNull(prefs.getVisibleAccounts())
    }

    @Test
    fun aContactAddedElsewhereShowsByItself() {
        assertTrue(model.availableAccounts.value.isEmpty())
        shadowOf(AccountManager.get(app)).addAccount(google)
        add("Nouveau", "0600000009")
        auk.waitUntil("the change to be taken") {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))
            "Nouveau" in shown() && model.availableAccounts.value == listOf(google)
        }
    }

    @Test
    fun onceTheAppIsClosedNothingListensToTheContactsAnyMore() {
        val observers = { shadowOf(app.contentResolver).getContentObservers(ContactsContract.Contacts.CONTENT_URI).size }
        val before = observers()
        ViewModelStore().apply { put("contacts", model) }.clear()
        assertEquals(before - 1, observers())
    }

    @Test
    fun comingBackToTheTabDoesNotReadTheContactsAgain() {
        val before = model.allContacts.value
        model.loadContacts()
        auk.rest()
        assertTrue(before === model.allContacts.value)
    }

    @Test
    fun anEmptyListIsReadAgainAsThePermissionMayHaveComeSince() {
        auk.contacts.refused = true
        repository.deleteContacts(model.privateContacts.value.map { it.id })
        val fresh = auk.model<ContactsViewModel>()
        fresh.loadContacts()
        auk.waitUntil("the refusal") { !fresh.isLoading.value }
        assertTrue(fresh.allContacts.value.isEmpty())
        auk.contacts.refused = false
        fresh.loadContacts()
        auk.waitUntil("the contacts") { fresh.allContacts.value.size == 4 }
    }

    @Test
    fun aContactsPageOpensOnWhatIsKnownThenOnItsDetails() = runBlocking {
        val id = idOf("bob")
        assertEquals("bob", model.cachedContact(id)?.name)
        assertEquals("Privée Personne", model.cachedContact(idOf("Privée Personne"))?.name)
        assertEquals("Cachée Personne", model.cachedContact(idOf("Cachée Personne"))?.name)
        assertNull(model.cachedContact("999"))
        assertNull(model.cachedFullContact(id))
        model.prefetchFullContact(id)
        val full = model.cachedFullContact(id)!!
        assertEquals(listOf("0600000003"), full.phones.map { it.number })
        repository.setCustomRingtone(id, "x")
        model.prefetchFullContact(id)
        assertNull("not read again", model.cachedFullContact(id)!!.customRingtone)
        assertEquals("x", model.getFullContactById(id)!!.customRingtone)
        assertEquals("x", model.cachedFullContact(id)!!.customRingtone)
        assertNull(model.getFullContactById("999"))

        val byNumber = model.getFullContactByNumber("0600000001")!!
        assertEquals(byNumber, model.cachedFullContact(byNumber.id))
        assertNull(model.getFullContactByNumber("0699999999"))
    }

    @Test
    fun aFavouriteTakesItsPlaceInTheOrderAndLeavesIt() {
        prefs.setFavoritesOrder(listOf("x"))
        val bob = model.allContacts.value.single { it.name == "bob" }
        model.toggleFavorite(bob)
        auk.waitUntil("the favourite") { model.allContacts.value.single { it.name == "bob" }.isFavorite }
        assertEquals(listOf("x", bob.id), prefs.getFavoritesOrder())
        model.toggleFavorite(model.allContacts.value.single { it.name == "bob" })
        auk.waitUntil("the end of it") { !model.allContacts.value.single { it.name == "bob" }.isFavorite }
        assertEquals(listOf("x"), prefs.getFavoritesOrder())
    }

    // Saving

    @Test
    fun aSavedContactShowsAtOnceAndItsAccountIsRememberedForTheNext() = runBlocking {
        val bob = model.getFullContactById(idOf("bob"))!!
        assertEquals(ContactSaveResult.SAVED, model.saveContact(bob.copy(name = "Bobby", givenName = "Bobby")))
        assertEquals("Bobby", model.cachedFullContact(bob.id)!!.name)
        assertEquals(work, model.accountForNewContact(listOf(google, work), null))
        auk.waitUntil("the list") { "Bobby" in shown() }

        model.saveContact(Contact(id = "", name = "P2", phoneNumbers = listOf("1"), isPrivate = true))
        assertEquals("a private contact has none to remember", work, model.accountForNewContact(listOf(google, work), null))
        model.saveContact(Contact(id = "0", name = "L", phoneNumbers = listOf("1")))
        assertNull("the last one went to the phone itself", model.accountForNewContact(listOf(google, work), null))
        assertNull("a new one has no page to open yet", model.cachedFullContact("0") ?: model.cachedFullContact(""))
    }

    @Test
    fun aFailedSaveIsToldAndKeepsWhatWasShown() = runBlocking {
        val bob = model.getFullContactById(idOf("bob"))!!
        auk.contacts.refused = true
        assertEquals(ContactSaveResult.FAILED, model.saveContact(bob.copy(name = "Bobby", givenName = "Bobby")))
        assertEquals("bob", model.cachedFullContact(bob.id)!!.name)
    }

    @Test
    fun aNewContactGoesWhereTheSettingsSay() {
        val both = listOf(google, work)
        assertFalse(model.savesNewContactsPrivately)
        assertNull(model.accountForNewContact(both, null))
        assertEquals(google, model.accountForNewContact(both, cloudDefaultAccount = google))
        assertNull("an account no longer there", model.accountForNewContact(listOf(work), cloudDefaultAccount = google))

        prefs.setString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, ContactStorage.of(work))
        assertEquals(work, model.accountForNewContact(both, google))
        assertEquals("the chosen one is gone", google, model.accountForNewContact(listOf(google), google))

        prefs.setString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, ContactStorage.LOCAL)
        assertNull(model.accountForNewContact(both, null))
        assertEquals("the system takes none in the phone itself", google, model.accountForNewContact(both, google))

        prefs.setString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, ContactStorage.PRIVATE)
        assertTrue(model.savesNewContactsPrivately)
    }

    // Deleting, moving, hiding

    @Test
    fun aDeletedContactLeavesNoTrace() = runBlocking {
        val bob = model.getFullContactById(idOf("bob"))!!
        prefs.setFavoritesOrder(listOf(bob.id, "x"))
        model.deleteContactNow(bob.id)
        assertNull(model.cachedFullContact(bob.id))
        assertEquals(listOf("x"), prefs.getFavoritesOrder())
        waitForList("3M", "Élan Durand", "Privée Personne", "Zoé Martin")
        model.deleteContact(idOf("3M"))
        waitForList("Élan Durand", "Privée Personne", "Zoé Martin")
    }

    @Test
    fun aSelectionIsDeletedWhole() = runBlocking {
        val ids = listOf(idOf("bob"), idOf("3M"))
        ids.forEach { model.getFullContactById(it) }
        prefs.setFavoritesOrder(listOf(ids[1], "x", ids[0]))
        model.deleteContacts(ids)
        waitForList("Élan Durand", "Privée Personne", "Zoé Martin")
        assertEquals(listOf("x"), prefs.getFavoritesOrder())
        assertNull(model.cachedFullContact(ids[0]) ?: model.cachedFullContact(ids[1]))
    }

    /** Android says nothing of them: they are not in its address book. */
    @Test
    fun everyChangeToAPrivateContactShowsAtOnce() = runBlocking {
        val private = model.getFullContactById(idOf("Privée Personne"))!!
        model.toggleFavorite(private)
        auk.waitUntil("the favourite") { model.allContacts.value.single { it.id == private.id }.isFavorite }
        model.saveContact(private.copy(name = "Autre Personne"))
        waitForList("3M", "Autre Personne", "bob", "Élan Durand", "Zoé Martin")
        model.deleteContactNow(private.id)
        waitForList("3M", "bob", "Élan Durand", "Zoé Martin")
        add("Alice", "0600000007", private = true)
        add("Carl", "0600000008", private = true)
        model.fetchContacts()
        waitForList("3M", "Alice", "bob", "Carl", "Élan Durand", "Zoé Martin")
        model.deleteContacts(listOf(idOf("Alice"), idOf("Carl")))
        waitForList("3M", "bob", "Élan Durand", "Zoé Martin")
    }

    @Test
    fun onlyAnEmptyListIsShownAsLoading() {
        val seen = mutableListOf<Boolean>()
        lateinit var watched: ContactsViewModel
        var contacts = emptyList<Contact>()
        val watching = object : IContactsRepository by repository {
            override fun getContacts(includePrivate: Boolean): List<Contact> = contacts.also { seen += watched.isLoading.value }
        }
        watched = auk.keep(ContactsViewModel(watching, prefs, app.contentResolver))
        fun read() {
            val before = seen.size
            watched.fetchContacts()
            auk.waitUntil("the contacts read") { seen.size > before && !watched.isLoading.value && watched.allContacts.value == contacts }
        }
        read()
        contacts = repository.getContacts().filterNot { it.isHidden }
        read()
        read()
        assertEquals(listOf(true, true, false), seen)
    }

    @Test
    fun contactsMoveBetweenAccountsAndAFailureIsTold() {
        model.moveContacts(listOf(idOf("bob")), google)
        auk.waitUntil("the move") { model.allContacts.value.single { it.name == "bob" }.accountType == google.type }
        assertEquals(0, failures)
        auk.contacts.refusesDeviceStorage = true
        model.moveContacts(listOf(idOf("Privée Personne")), null)
        auk.waitUntil("the failure") { failures == 1 }
        model.makeContactPublic(idOf("Privée Personne"))
        auk.waitUntil("the second failure") { failures == 2 }
        auk.contacts.refusesDeviceStorage = false
        model.makeContactPublic(idOf("Privée Personne"))
        auk.waitUntil("the contact made public") { model.privateContacts.value.map { it.name } == listOf("Cachée Personne") }
        assertEquals(2, failures)
    }

    @Test
    fun privateContactsKnowTheAccountTheyAllCameFrom() = runBlocking {
        shadowOf(AccountManager.get(app)).addAccount(google)
        model.makeContactPrivate(idOf("Élan Durand"))
        auk.waitUntil("the move") { model.privateContacts.value.size == 3 }
        val moved = idOf("Élan Durand")
        assertEquals(google, model.getHomeAccount(listOf(moved)))
        assertNull("they do not share one", model.getHomeAccount(listOf(moved, idOf("Privée Personne"))))
    }

    @Test
    fun aContactIsHiddenAndShownAgain() {
        model.setContactsHidden(listOf(idOf("Privée Personne")), true)
        waitForList("3M", "bob", "Élan Durand", "Zoé Martin")
        model.setContactsHidden(listOf(idOf("Privée Personne"), idOf("Cachée Personne")), false)
        waitForList("3M", "bob", "Cachée Personne", "Élan Durand", "Privée Personne", "Zoé Martin")
    }

    // The rest

    @Test
    fun theAccountsOfThePhoneAreListed() = runBlocking {
        shadowOf(AccountManager.get(app)).addAccount(google)
        val fresh = auk.model<ContactsViewModel>()
        auk.waitUntil("the accounts at the start") { fresh.availableAccounts.value == listOf(google) }
        model.fetchAccounts()
        auk.waitUntil("the accounts") { model.availableAccounts.value == listOf(google) && model.writableAccounts.value == listOf(google) }
        assertNull(model.getCloudDefaultAccount())
        auk.contacts.cloudDefaultAccount = google
        assertEquals(google, model.getCloudDefaultAccount())
    }

    @Test
    fun aRingtoneIsSetOnAContact() {
        val id = idOf("bob")
        model.setCustomRingtone(id, "content://tone")
        auk.waitUntil("the ringtone") { repository.getContactById(id)!!.customRingtone == "content://tone" }
    }

    @Test
    fun aSlowReadingDoesNotTakeAwayAContactALaterOneFound() {
        val slow = SlowReading()
        val watched = auk.keep(ContactsViewModel(object : IContactsRepository by repository {
            override fun getContacts(includePrivate: Boolean) = slow.of { repository.getContacts(includePrivate) }
        }, prefs, app.contentResolver))
        watched.fetchContacts()
        slow.waitUntilRead()
        add("Arrivée Depuis", "0600000008")
        add("Privée Depuis", "0600000009", private = true)
        fun all() = (watched.allContacts.value + watched.privateContacts.value).map { it.name }
        watched.fetchContacts()
        auk.waitUntil("the later reading") { "Privée Depuis" in all() }
        slow.release()
        assertTrue("${all()}", "Arrivée Depuis" in all() && "Privée Depuis" in all())
        watched.deleteContact(idOf("Arrivée Depuis"))
        auk.waitUntil("the next one") { "Arrivée Depuis" !in all() }
    }

    @Test
    fun takingTheSpacesOutEndsWithTheNewListShown() {
        add("Espaces", "06 00 00 00 08")
        model.formatAllPhoneNumbers()
        auk.waitUntil("the numbers") { model.allContacts.value.any { it.phoneNumbers == listOf("0600000008") } && model.standardizeProgress.value == null }
    }

    @Test
    fun theProgressIsTheShareOfTheContactsDone() {
        lateinit var watched: ContactsViewModel
        val seen = mutableListOf<Float?>()
        val slow = object : IContactsRepository by repository {
            override fun formatAllPhoneNumbers(onProgress: ((current: Int, total: Int) -> Unit)?) {
                seen += watched.standardizeProgress.value
                for ((current, total) in listOf(1 to 4, 4 to 4, 0 to 0)) {
                    onProgress!!(current, total)
                    seen += watched.standardizeProgress.value
                }
            }
        }
        watched = auk.keep(ContactsViewModel(slow, prefs, app.contentResolver))
        watched.formatAllPhoneNumbers()
        auk.waitUntil("the end") { seen.size == 4 && watched.standardizeProgress.value == null }
        assertEquals(listOf<Float?>(0f, 0.25f, 1f, 1f), seen)
    }

    @Test
    fun privateContactsGoToAFileAndBack() {
        val file = File(app.cacheDir, "private.vcf").apply { createNewFile() }
        model.exportPrivateContacts(Uri.fromFile(file))
        auk.waitUntil("the file") { "END:VCARD" in file.readText() }
        file.writeText("BEGIN:VCARD\nFN:Importée\nTEL:1\nEND:VCARD\n")
        model.importPrivateContacts(Uri.fromFile(file))
        auk.waitUntil("the import") { "Importée" in shown() }
        assertTrue(model.privateContacts.value.any { it.name == "Importée" })
    }
}

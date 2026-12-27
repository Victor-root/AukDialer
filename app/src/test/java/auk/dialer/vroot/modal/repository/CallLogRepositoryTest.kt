package auk.dialer.vroot.modal.repository

import android.content.ContentValues
import android.graphics.Color
import android.provider.CallLog.Calls
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.db.AukDatabase
import auk.dialer.vroot.modal.`interface`.ICallLogRepository
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeLabelledCallLogProvider
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.picture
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

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class CallLogRepositoryTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var repository: ICallLogRepository
    private lateinit var contacts: IContactsRepository
    private lateinit var prefs: PreferenceManager
    private val hiddenCalls get() = auk.get<AukDatabase>().hiddenCallDao().getAll()
    private val phonesCalls get() = auk.calls.rows("SELECT number, type, date, duration, subscription_component_name, subscription_id FROM calls ORDER BY date")

    @Before
    fun setUp() {
        repository = auk.get()
        contacts = auk.get()
        prefs = PreferenceManager(app)
    }

    /** A call as the phone logs it. */
    private fun log(number: String?, date: Long, type: Int = Calls.INCOMING_TYPE, presentation: Int? = Calls.PRESENTATION_ALLOWED, fill: ContentValues.() -> Unit = {}) {
        app.contentResolver.insert(Calls.CONTENT_URI, ContentValues().apply {
            put(Calls.NUMBER, number)
            put(Calls.DATE, date)
            put(Calls.TYPE, type)
            put(Calls.DURATION, 60)
            put(Calls.NUMBER_PRESENTATION, presentation)
            fill()
        })
    }

    private fun addContact(name: String, number: String, private: Boolean = false, hidden: Boolean = false): String {
        contacts.saveContact(Contact(id = "", name = name, phoneNumbers = listOf(number), isPrivate = private))
        val id = contacts.getContacts().single { it.name == name }.id
        if (hidden) contacts.setContactsHidden(listOf(id), true)
        return id
    }

    private fun keepHiddenCallsOut(kept: Boolean) =
        prefs.setInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, if (kept) CallLogRepository.HIDDEN_CALLS_KEPT_OUT else 0)

    @Test
    fun callsComeNewestFirstWithAllTheyCarry() {
        log("0612345678", 100, Calls.MISSED_TYPE)
        log("0476000001", 300, Calls.OUTGOING_TYPE)
        log("0700000000", 200)
        val calls = repository.getCalls()
        assertEquals(listOf(300L, 200L, 100L), calls.map { it.date })
        assertEquals(
            CallLogEntry(
                id = 1, number = "0612345678", name = "0612345678", type = Calls.MISSED_TYPE, date = 100, duration = 60, photoUri = null,
                contactId = null, types = listOf(Calls.MISSED_TYPE), ids = listOf(1)
            ),
            calls[2]
        )
    }

    @Test
    fun aCallIsGivenTheContactOfItsNumberInAnyForm() {
        val id = addContact("Alice", "+33 6 12 34 56 78")
        log("0612345678", 1) { put(Calls.CACHED_NAME, "Old name") }
        repository.getCalls().single().let { assertEquals("Alice" to id, it.name to it.contactId) }
    }

    @Test
    fun theContactsOwnPhotoWinsOverTheOneThePhoneRemembers() {
        contacts.saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), photoUri = picture(Color.RED).toString()))
        log("0612345678", 1) { put(Calls.CACHED_PHOTO_URI, "content://old") }
        assertEquals(contacts.getContacts().single().photoUri, repository.getCalls().single().photoUri)
    }

    @Test
    fun aPrivateContactIsNamedInTheCallsToo() {
        val id = addContact("Alice", "0612345678", private = true)
        log("+33612345678", 1)
        repository.getCalls().single().let {
            assertEquals("Alice" to id, it.name to it.contactId)
            assertFalse(it.isHiddenContact)
        }
    }

    @Test
    fun withoutAContactThePhonesOwnNamePhotoAndLinkServe() {
        log("0612345678", 2) {
            put(Calls.CACHED_NAME, "Pizzeria")
            put(Calls.CACHED_PHOTO_URI, "content://photo")
            put(Calls.CACHED_LOOKUP_URI, "content://com.android.contacts/contacts/lookup/0r1-abc/42")
        }
        log("0700000000", 1) {
            put(Calls.CACHED_NAME, " ")
            put(Calls.CACHED_LOOKUP_URI, "content://com.android.contacts/contacts/lookup/0r1-abc")
        }
        val (known, unknown) = repository.getCalls()
        assertEquals(Triple("Pizzeria", "content://photo", "42"), Triple(known.name, known.photoUri, known.contactId))
        assertEquals("0700000000" to "0r1-abc", unknown.name to unknown.contactId)
    }

    @Test
    fun aWithheldNumberIsNamedForWhatItIsAndTiedToNoOne() {
        addContact("Alice", "0612345678")
        log("0612345678", 4, presentation = Calls.PRESENTATION_RESTRICTED) { put(Calls.CACHED_NAME, "Alice"); put(Calls.CACHED_PHOTO_URI, "x"); put(Calls.CACHED_LOOKUP_URI, "a/1") }
        log("-2", 3)
        log(null, 2, presentation = Calls.PRESENTATION_UNKNOWN)
        log("", 1, presentation = Calls.PRESENTATION_PAYPHONE)
        val calls = repository.getCalls()
        assertEquals(listOf("Numéro masqué", "Numéro masqué", "Numéro inconnu", "Cabine téléphonique"), calls.map { it.name })
        assertTrue(calls.all { it.number.isEmpty() && it.contactId == null && it.photoUri == null })
    }

    @Test
    fun aBlockedCallIsMarked() {
        log("0612345678", 2, Calls.BLOCKED_TYPE)
        log("0612345678", 1, Calls.REJECTED_TYPE)
        assertEquals(listOf(true, false), repository.getCalls().map { it.isBlocked })
    }

    @Test
    fun aCallNamesTheSimItWentThrough() {
        val sim = addSim("two", "Orange")
        log("1", 4) { put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, sim.componentName.flattenToString()); put(Calls.PHONE_ACCOUNT_ID, "two") }
        log("1", 3) { put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, sim.componentName.flattenToString()); put(Calls.PHONE_ACCOUNT_ID, "gone") }
        log("1", 2) { put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, "not a component"); put(Calls.PHONE_ACCOUNT_ID, "two") }
        log("1", 1) { put(Calls.PHONE_ACCOUNT_ID, "two") }
        assertEquals(listOf("Orange", null, null, null), repository.getCalls().map { it.simLabel })
    }

    @Test
    fun aPhoneThatLogsTheSimsLabelIsBelieved() {
        FakeLabelledCallLogProvider.install()
        log("1", 2) { put("phone_account_label", "Travail") }
        log("1", 1) { put("phone_account_label", "") }
        assertEquals(listOf("Travail", null), repository.getCalls().map { it.simLabel })
    }

    @Test
    fun withoutAccessTheListIsEmptyAndNothingCrashes() {
        log("0612345678", 1)
        auk.calls.refused = true
        assertTrue(repository.getCalls().isEmpty())
        repository.deleteCallLog("0612345678")
        repository.deleteCallLogsByIds(listOf(1))
        repository.clearCallLogs()
        assertFalse(repository.saveCallLog(entry("1", 1)))
        auk.calls.refused = false
        assertEquals(1, repository.getCalls().size)
        auk.contacts.refused = true
        assertEquals("without the contacts, the calls still show", 1, repository.getCalls().size)
    }

    // Hidden contacts

    @Test
    fun aHiddenContactsCallShowsItsNumberAlone() {
        addContact("Alice", "0612345678", private = true, hidden = true)
        log("0612345678", 1) { put(Calls.CACHED_NAME, "Alice"); put(Calls.CACHED_PHOTO_URI, "x"); put(Calls.CACHED_LOOKUP_URI, "a/1") }
        repository.getCalls().single().let {
            assertTrue(it.isHiddenContact)
            assertEquals("0612345678", it.name)
            assertNull(it.contactId)
            assertNull(it.photoUri)
        }
        assertEquals("still in the phone's call log", 1, phonesCalls.size)
        assertTrue(hiddenCalls.isEmpty())
    }

    @Test
    fun keptOutAHiddenContactsCallsLeaveThePhonesLog() {
        val sim = addSim("two", "Orange")
        addContact("Alice", "0612345678", private = true, hidden = true)
        log("+33612345678", 100, Calls.MISSED_TYPE) { put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, sim.componentName.flattenToString()); put(Calls.PHONE_ACCOUNT_ID, "two") }
        log("0700000000", 200)
        log(null, 50, presentation = Calls.PRESENTATION_UNKNOWN)
        log("", 60, presentation = Calls.PRESENTATION_UNKNOWN)
        keepHiddenCallsOut(true)

        val calls = repository.getCalls()
        assertEquals(listOf("", "", "0700000000"), phonesCalls.map { it[0].orEmpty() })
        assertEquals(listOf(200L, 100L, 60L, 50L), calls.map { it.date })
        calls[1].let {
            assertTrue("an id of its own", it.id < 0 && it.ids == listOf(it.id))
            assertEquals("+33612345678", it.number)
            assertEquals("+33612345678", it.name)
            assertEquals(Calls.MISSED_TYPE, it.type)
            assertEquals(listOf(Calls.MISSED_TYPE), it.types)
            assertEquals(60, it.duration)
            assertEquals("Orange", it.simLabel)
            assertTrue(it.isHiddenContact)
            assertFalse(it.isBlocked)
        }
        assertEquals("read again, nothing moves twice", calls, repository.getCalls())
    }

    @Test
    fun shownAgainTheCallsGoBackAsTheyWere() {
        val id = addContact("Alice", "0612345678", private = true, hidden = true)
        log("0612345678", 100, Calls.MISSED_TYPE) { put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, "a/b"); put(Calls.PHONE_ACCOUNT_ID, "two") }
        log("0612345678", 200, Calls.OUTGOING_TYPE)
        val before = phonesCalls
        keepHiddenCallsOut(true)
        repository.getCalls()
        assertTrue(phonesCalls.isEmpty())

        contacts.setContactsHidden(listOf(id), false)
        assertEquals(listOf(200L, 100L), repository.getCalls().map { it.date })
        assertEquals(before, phonesCalls)
        assertEquals("not counted as new", listOf("0", "0"), auk.calls.rows("SELECT new FROM calls").map { it[0] })
        assertTrue(hiddenCalls.isEmpty())
    }

    @Test
    fun theOptionTurnedOffPutsTheCallsBack() {
        addContact("Alice", "0612345678", private = true, hidden = true)
        log("0612345678", 100)
        keepHiddenCallsOut(true)
        repository.getCalls()
        keepHiddenCallsOut(false)
        assertTrue(repository.getCalls().single().isHiddenContact)
        assertEquals(1, phonesCalls.size)
    }

    @Test
    fun aCallThePhoneTakesNotBackIsNotLost() {
        val id = addContact("Alice", "0612345678", private = true, hidden = true)
        log("0612345678", 100)
        keepHiddenCallsOut(true)
        repository.getCalls()
        contacts.setContactsHidden(listOf(id), false)
        auk.calls.refusesInserts = true
        assertEquals(1, repository.getCalls().size)
        assertEquals(1, hiddenCalls.size)
        auk.calls.refusesInserts = false
        repository.getCalls()
        assertTrue(hiddenCalls.isEmpty())
        assertEquals(1, phonesCalls.size)
    }

    // Writing

    private fun entry(number: String, date: Long, type: Int = Calls.INCOMING_TYPE) =
        CallLogEntry(id = 0, number = number, name = null, type = type, date = date, duration = 30, photoUri = null, contactId = null)

    @Test
    fun aRestoredCallIsAddedOnce() {
        assertTrue(repository.saveCallLog(entry("0612345678", 100, Calls.OUTGOING_TYPE)))
        assertTrue(repository.saveCallLog(entry("0612345678", 100, Calls.OUTGOING_TYPE)))
        assertEquals(listOf(listOf("0612345678", "2", "100", "30", null, null)), phonesCalls)
        repository.saveCallLog(entry("0612345678", 101, Calls.OUTGOING_TYPE))
        repository.saveCallLog(entry("0612345678", 100, Calls.MISSED_TYPE))
        repository.saveCallLog(entry("0700000000", 100, Calls.OUTGOING_TYPE))
        assertEquals("another time, kind or number is another call", 4, phonesCalls.size)
        assertEquals(setOf("0"), auk.calls.rows("SELECT new FROM calls").map { it[0] }.toSet())
        auk.calls.refusesInserts = true
        assertFalse(repository.saveCallLog(entry("1", 1)))
    }

    @Test
    fun deletingANumbersCallsReachesThoseKeptOutToo() {
        addContact("Alice", "0612345678", private = true, hidden = true)
        log("0612345678", 100)
        log("0700000000", 200)
        keepHiddenCallsOut(true)
        repository.getCalls()
        repository.deleteCallLog("+33612345678")
        assertEquals(listOf("0700000000"), repository.getCalls().map { it.number })
        repository.deleteCallLog("0700000000")
        assertTrue(repository.getCalls().isEmpty())
    }

    @Test
    fun callsAreDeletedOneByOneWhereverTheyAre() {
        addContact("Alice", "0612345678", private = true, hidden = true)
        log("0612345678", 100)
        log("0612345678", 150)
        log("0700000000", 200)
        log("0700000000", 250)
        keepHiddenCallsOut(true)
        val calls = repository.getCalls()
        repository.deleteCallLogsByIds(listOf(calls[0].id, calls[3].id))
        assertEquals(listOf(200L, 150L), repository.getCalls().map { it.date })
        repository.deleteCallLogsByIds(emptyList())
        assertEquals(2, repository.getCalls().size)
        repository.deleteCallLogsByIds(repository.getCalls().map { it.id })
        assertTrue(repository.getCalls().isEmpty())
    }

    @Test
    fun clearingTheHistoryLeavesNoCallAnywhere() {
        addContact("Alice", "0612345678", private = true, hidden = true)
        log("0612345678", 100)
        log("0700000000", 200)
        keepHiddenCallsOut(true)
        repository.getCalls()
        repository.clearCallLogs()
        assertTrue(phonesCalls.isEmpty() && hiddenCalls.isEmpty())
    }

    @Test
    fun aLongSelectionIsDeletedWhole() {
        repeat(1200) { log("0700000000", it.toLong()) }
        repository.deleteCallLogsByIds(repository.getCalls().map { it.id })
        assertTrue(phonesCalls.isEmpty())
    }
}

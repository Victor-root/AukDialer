package auk.dialer.vroot.controller

import android.content.ContentValues
import android.os.Looper
import android.provider.CallLog.Calls
import androidx.lifecycle.ViewModelStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.CallLogFilter
import auk.dialer.vroot.modal.data.CallLogSort
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.repository.CallLogRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.app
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
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class CallLogViewModelTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var model: CallLogViewModel
    private lateinit var prefs: PreferenceManager

    @Before
    fun setUp() {
        prefs = auk.get()
        model = auk.get()
    }

    private fun log(number: String, date: Long) {
        app.contentResolver.insert(Calls.CONTENT_URI, ContentValues().apply {
            put(Calls.NUMBER, number); put(Calls.DATE, date); put(Calls.TYPE, Calls.INCOMING_TYPE); put(Calls.DURATION, 0)
        })
    }

    private fun waitForCalls(vararg dates: Long) =
        auk.waitUntil("the calls of ${dates.toList()}") {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
            !model.isLoading.value && model.allCalls.value.map { it.date } == dates.toList()
        }

    @Test
    fun theCallsAreLoadedWithTheirIndex() {
        assertTrue(model.isLoading.value)
        log("0612345678", 100)
        log("0700000000", 200)
        model.fetchLogs()
        waitForCalls(200, 100)
        assertEquals(listOf(100L), model.callIndex.value.callsOf(null, listOf("+33612345678")).map { it.date })
    }

    @Test
    fun aNewCallShowsByItself() {
        model.fetchLogs()
        waitForCalls()
        log("0612345678", 100)
        waitForCalls(100)
    }

    @Test
    fun callsAreDeletedByNumberByIdOrAllTogether() {
        for (date in 1L..5) log(if (date < 3) "0612345678" else "0700000000", date)
        model.fetchLogs()
        waitForCalls(5, 4, 3, 2, 1)
        model.deleteCallLog("0612345678")
        waitForCalls(5, 4, 3)
        model.deleteCallLogsByIds(listOf(model.allCalls.value[1].id))
        waitForCalls(5, 3)
        model.clearCallLogs()
        waitForCalls()
    }

    @Test
    fun theSortIsRememberedAndTheFilterIsNot() {
        assertEquals(CallLogSort.Newest, model.sortOrder.value)
        model.setSortOrder(CallLogSort.MostCalled)
        model.setFilter(CallLogFilter.Missed)
        assertEquals(CallLogFilter.Missed, model.selectedFilter.value)
        assertEquals(CallLogSort.MostCalled, model.sortOrder.value)
        val fresh = auk.get<CallLogViewModel>()
        assertEquals(CallLogSort.MostCalled, fresh.sortOrder.value)
        assertEquals(CallLogFilter.All, fresh.selectedFilter.value)
    }

    @Test
    fun theCallsOfHiddenContactsKeptOutOnlyShowOnTheirPage() {
        val contacts = auk.get<IContactsRepository>()
        contacts.saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), isPrivate = true))
        log("0612345678", 100)
        log("0700000000", 200)
        contacts.setContactsHidden(contacts.getContacts().map { it.id }, true)
        model.setHiddenNumbers(emptySet())
        model.fetchLogs()
        waitForCalls(200, 100)

        prefs.setInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, CallLogRepository.HIDDEN_CALLS_KEPT_OUT)
        model.setHiddenNumbers(setOf("0612345678"))
        waitForCalls(200)
        assertEquals(1, model.callIndex.value.callsOf(null, listOf("0612345678")).size)
    }

    @Test
    fun deletingCallsKeptOutOfThePhonesHistoryShowsAtOnce() {
        val contacts = auk.get<IContactsRepository>()
        contacts.saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), isPrivate = true))
        contacts.setContactsHidden(contacts.getContacts().map { it.id }, true)
        prefs.setInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, CallLogRepository.HIDDEN_CALLS_KEPT_OUT)
        val kept = { model.callIndex.value.callsOf(null, listOf("0612345678")) }
        for (delete in listOf({ model.deleteCallLog("0612345678") }, { model.deleteCallLogsByIds(kept().map { it.id }) }, { model.clearCallLogs() })) {
            log("0612345678", 100)
            model.fetchLogs()
            auk.waitUntil("the call") { kept().size == 1 && auk.calls.rows("SELECT * FROM calls").isEmpty() }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            Thread.sleep(50)
            delete()
            auk.waitUntil("its end") { kept().isEmpty() }
        }
    }

    @Test
    fun onceTheAppIsClosedNothingListensToTheCallsAnyMore() {
        val observers = { shadowOf(app.contentResolver).getContentObservers(Calls.CONTENT_URI).size }
        assertEquals(1, observers())
        ViewModelStore().apply { put("calls", model) }.clear()
        assertEquals(0, observers())
    }

    @Test
    fun theHiddenContactsKnownForTheFirstTimeReloadNothing() {
        model.fetchLogs()
        waitForCalls()
        val before = model.callIndex.value
        model.setHiddenNumbers(setOf("1"))
        model.setHiddenNumbers(setOf("1"))
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(50)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(before === model.callIndex.value)
        assertFalse(model.isLoading.value)
        model.setHiddenNumbers(emptySet())
        auk.waitUntil("a new read") { before !== model.callIndex.value }
    }
}

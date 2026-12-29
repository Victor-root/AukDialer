package auk.dialer.vroot.modal.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class CallLogTest {
    private val machineZone = TimeZone.getDefault()
    private var nextId = 1L

    @Before
    fun setUp() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))

    @After
    fun tearDown() = TimeZone.setDefault(machineZone)

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 5, day, hour, minute).atZone(ZoneId.of("Europe/Paris")).toInstant().toEpochMilli()

    private fun call(number: String, date: Long = 0, type: Int = 1, name: String? = number, contactId: String? = null): CallLogEntry {
        val id = nextId++
        return CallLogEntry(id, number, name, type, date, 0, null, contactId, types = listOf(type), ids = listOf(id))
    }

    @Test
    fun callsInARowWithOneNumberFoldIntoOneRow() {
        val rows = listOf(call("1", at(4, 10), type = 3), call("1", at(4, 9), type = 2), call("2", at(4, 8)), call("1", at(4, 7))).groupedConsecutive()
        assertEquals(listOf("1", "2", "1"), rows.map { it.number })
        assertEquals(listOf(3, 2), rows[0].types)
        assertEquals(listOf(1L, 2L), rows[0].ids)
        assertEquals("the newest call's", at(4, 10), rows[0].date)
        assertEquals(listOf(2, 1, 1), rows.map { it.count })
    }

    @Test
    fun aRowNeverSpansTwoDays() {
        val rows = listOf(call("1", at(5, 0, 10)), call("1", at(4, 23, 50)), call("1", at(4, 23, 40))).groupedConsecutive()
        assertEquals(listOf(1, 2), rows.map { it.count })
    }

    @Test
    fun theSameNumberUnderAnotherNameStaysApart() {
        assertEquals(2, listOf(call("", at(4, 2), name = "Numéro masqué"), call("", at(4, 1), name = "Cabine")).groupedConsecutive().size)
    }

    @Test
    fun foldedByCallerEachPersonHasOneRow() {
        val rows = listOf(
            call("0612345678", 9, type = 3, contactId = "7"), call("2", 8), call("0476000001", 7, type = 1, contactId = "7"), call("2", 6)
        ).foldedByCaller()
        assertEquals(listOf("0612345678", "2"), rows.map { it.number })
        assertEquals(listOf(3, 1), rows[0].types)
        assertEquals(listOf(1L, 3L), rows[0].ids)
        assertEquals(9, rows[0].date)
        assertEquals(2, rows[1].count)
    }

    @Test
    fun aCallAloneCountsOnce() {
        assertEquals(1, call("1").copy(types = emptyList()).count)
    }

    @Test
    fun onlyNumbersThatAreNoContactsAndKnownCanBeTaggedTogether() {
        assertEquals(listOf("1", "2"), listOf(call("1"), call("2"), call("1")).taggableNumbers())
        assertTrue(emptyList<CallLogEntry>().taggableNumbers().isEmpty())
        assertTrue(listOf(call("1"), call("2", contactId = "7")).taggableNumbers().isEmpty())
        assertTrue(listOf(call("1"), call("")).taggableNumbers().isEmpty())
    }

    @Test
    fun aPersonsCallsAreFoundByContactAndByAnyFormOfTheirNumbers() {
        val calls = listOf(
            call("0476000001", contactId = "7"), call("+33612345678"), call("0799999999"), call("0612345678,12"), call("0612345678", contactId = "8")
        )
        val index = CallLogIndex(calls)
        assertEquals(listOf(calls[0], calls[1], calls[3], calls[4]), index.callsOf("7", listOf("06 12 34 56 78")))
        assertEquals(listOf(calls[0]), index.callsOf("7", emptyList()))
        assertEquals(listOf(calls[1], calls[3], calls[4]), index.callsOf(null, listOf("0612345678")))
        assertTrue(index.callsOf("9", listOf("0611111111")).isEmpty())
        assertTrue(CallLogIndex().callsOf("7", listOf("0612345678")).isEmpty())
    }

    @Test
    fun aShortNumbersCallsAreFoundToo() {
        val calls = listOf(call("112"), call("0612345678"), call("15"), call("+33 112"))
        assertEquals(listOf(calls[0]), CallLogIndex(calls).callsOf(null, listOf("112")).filter { it.number == "112" })
        assertEquals(listOf(calls[2]), CallLogIndex(calls).callsOf(null, listOf("15")))
        assertEquals(listOf(calls[1]), CallLogIndex(calls).callsOf(null, listOf("0612345678")))
    }

    @Test
    fun aCallIsFoundOnceThoughItMatchesTwice() {
        val calls = listOf(call("0612345678", contactId = "7"))
        assertEquals(calls, CallLogIndex(calls).callsOf("7", listOf("0612345678", "+33612345678")))
    }

    @Test
    fun theSortSavedIsFoundAgainElseTheNewestFirst() {
        CallLogSort.entries.forEach { assertEquals(it, CallLogSort.fromOrdinal(it.ordinal)) }
        assertEquals(CallLogSort.Newest, CallLogSort.fromOrdinal(-1))
        assertEquals(CallLogSort.Newest, CallLogSort.fromOrdinal(99))
        assertEquals(listOf(CallLogSort.MostCalled, CallLogSort.Name), CallLogSort.entries.filter { it.foldsByNumber })
    }

    /** What is saved is the place of each choice: moving one would change the users' settings. */
    @Test
    fun theSavedPlaceOfEachSortNeverMoves() {
        assertEquals(listOf("Newest", "Oldest", "MostCalled", "Name"), CallLogSort.entries.map { it.name }.take(4))
        assertEquals(listOf("Newest", "Oldest", "Unread", "Name"), VoicemailSort.entries.map { it.name }.take(4))
        assertEquals(listOf("Newest", "Oldest", "Longest", "Name"), RecordingSort.entries.map { it.name }.take(4))
        assertEquals(listOf("Manual", "Name", "MostCalled"), FavoritesSort.entries.map { it.name }.take(3))
        assertEquals(listOf("Grid", "List"), FavoritesLayout.entries.map { it.name }.take(2))
        assertEquals(VoicemailSort.Newest, VoicemailSort.entries.atOrFirst(12))
        assertEquals(VoicemailSort.Name, VoicemailSort.entries.atOrFirst(3))
    }

    @Test
    fun aVoicemailBelongsToTheAppThatImportedIt() {
        val message = Voicemail(1, "1", 0, 1, false, true, "auk.dialer.vroot", null)
        assertTrue(message.isOwnedBy("auk.dialer.vroot"))
        assertEquals(false, message.copy(sourcePackage = null).isOwnedBy("auk.dialer.vroot"))
    }
}

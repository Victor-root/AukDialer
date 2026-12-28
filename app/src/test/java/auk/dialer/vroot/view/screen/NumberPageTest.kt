package auk.dialer.vroot.view.screen

import android.provider.CallLog.Calls
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.BlockedNumbersManager
import auk.dialer.vroot.controller.util.NumberTagColors
import auk.dialer.vroot.controller.util.NumberTagDuration
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.tagFor
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.copied
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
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

/** The page of a number that is no contact, and the whole history of one. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class NumberPageTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var tags: NumberTagStore
    private val number = "0476000001"
    private val shown = "04 76 00 00 01"
    private val now = System.currentTimeMillis()
    private val day = 24 * 3_600_000L

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        FakeBlockedNumberProvider.install()
        tags = auk.get()
    }

    private fun openPage() {
        if (auk.calls.rows("SELECT _id FROM calls").isEmpty()) logCall(number, now)
        screen.open()
        screen.waitUntil("the call") { screen.sees(shown) }
        screen.tap(shown)
        screen.waitUntil("its page") { screen.sees(R.string.contact_details_info_title) }
    }

    private fun openHistory() {
        openPage()
        screen.waitUntil("the calls") { runCatching { screen.scrollTo(R.string.contact_show_full_history) }.isSuccess }
        screen.tap(R.string.contact_show_full_history)
        screen.waitUntil("the history") { screen.sees(app.getString(R.string.call_history_with_contact, shown)) }
    }

    private fun string(id: Int) = app.getString(id)
    private fun tag() = tags.tags.value?.tagFor(number)
    private fun isBlocked() = BlockedNumbersManager.isBlocked(app, number)

    @Test
    fun itCanBeCalledCopiedAndWrittenTo() {
        openPage()
        screen.tap(R.string.contact_details_call)
        screen.tap(R.string.label_unknown_number)
        assertEquals(listOf("tel:$number", "tel:$number"), placedCalls.map { it.first })
        screen.tap(R.string.action_message)
        assertEquals("sms:$number", screen.sent().last().dataString)
        screen.hold(string(R.string.label_unknown_number))
        screen.tap(R.string.contact_copy_to_clipboard)
        assertEquals(number, copied)
    }

    @Test
    fun itCanBeSavedAsAContactFromThreePlaces() {
        openPage()
        fun formHasIt() {
            screen.waitUntil("the form with the number") { screen.sees(R.string.contact_create_title) && screen.sees(number) }
            screen.back()
        }
        screen.tap(R.string.action_add_contact)
        formHasIt()
        screen.tap(R.string.contact_add_to_contacts)
        formHasIt()
        screen.hold(string(R.string.label_unknown_number))
        screen.tap(R.string.contact_add_to_contacts)
        formHasIt()
    }

    @Test
    fun itIsBlockedThenUnblocked() {
        openPage()
        screen.tap(R.string.action_block_number)
        assertTrue(isBlocked())
        screen.waitUntil("the button to turn") { screen.sees(R.string.action_unblock_number) }
        screen.tap(R.string.action_unblock_number)
        assertFalse(isBlocked())
        screen.waitUntil("the button to turn back") { screen.sees(R.string.action_block_number) }
        screen.hold(string(R.string.label_unknown_number))
        screen.tap(R.string.action_block_number)
        assertTrue(isBlocked())
    }

    @Test
    fun itCanBeTaggedForAWhileInAColour() {
        openPage()
        screen.tap(R.string.number_tag_add)
        assertFalse("nothing to save yet", screen.isEnabled(string(R.string.action_save)))
        screen.type(R.string.number_tag_label, "Livreur du samedi matin avant dix heures")
        assertTrue("cut to what fits", screen.tells("Livreur du samedi matin avant "))
        screen.type(R.string.number_tag_label, "Livreur")
        screen.tap("Rouge")
        screen.tap(R.string.number_tag_week)
        screen.tap(R.string.action_save)
        screen.waitUntil("the tag") { screen.sees("Livreur") }
        val tag = tag()!!
        assertEquals("the red one", NumberTagColors.first(), tag.color)
        assertEquals("a week", 7.0, (tag.expiresAt!! - now) / day.toDouble(), 1.1)
        assertTrue("${screen.texts()}", screen.tells(app.getString(R.string.number_tag_until, "").trim()))
    }

    @Test
    fun aTagChangedKeepsItsEndUnlessAnotherIsPicked() {
        tags.set(number, "Livreur", NumberTagDuration.Day, NumberTagColors.first())
        val end = tag()!!.expiresAt!!
        openPage()
        screen.waitUntil("the tag") { screen.sees("Livreur") }
        screen.tap("Livreur")
        fun saysUntil() = screen.tells(app.getString(R.string.number_tag_until, "").trim())
        assertTrue("${screen.texts()}", saysUntil())
        screen.tap(R.string.number_tag_color_default)
        screen.tap(R.string.action_save)
        screen.waitUntil("no colour of its own") { tag()!!.color == null }
        assertEquals(end, tag()!!.expiresAt)
        screen.tap("Livreur")
        screen.tap(R.string.number_tag_week)
        screen.tap(R.string.action_save)
        screen.waitUntil("later") { tag()!!.expiresAt!! > end + 5 * day }
    }

    @Test
    fun aTagIsChangedOrTakenOff() {
        tags.set(number, "Livreur", null, null)
        openPage()
        screen.waitUntil("the tag") { screen.sees("Livreur") }
        screen.tap("Livreur")
        assertTrue(screen.sees(R.string.number_tag_edit))
        screen.type(R.string.number_tag_label, "Voisin")
        screen.tap(R.string.action_save)
        screen.waitUntil("the other tag") { screen.sees("Voisin") && !screen.sees("Livreur") }
        assertEquals("Voisin", tag()!!.label)
        screen.hold(string(R.string.label_unknown_number))
        screen.tap(R.string.number_tag_edit)
        screen.tap(R.string.number_tag_remove)
        screen.waitUntil("no tag") { screen.sees(R.string.number_tag_add) }
        assertNull(tag())
    }

    // Its history

    private fun logSeveral() {
        logCall(number, now - 1000, duration = 65)
        logCall(number, now - 2000, Calls.MISSED_TYPE, duration = 0)
        logCall(number, now - day, Calls.OUTGOING_TYPE, duration = 5)
        logCall(number, now - 2 * day, Calls.OUTGOING_TYPE, duration = 0)
        logCall("0476000002", now - 3000)
    }
    /** The calls listed, by their kind. */
    private fun kinds() = screen.texts().filter { it in listOf(R.string.call_type_incoming, R.string.call_type_outgoing, R.string.call_type_missed).map(::string) }
    private val received get() = string(R.string.call_type_incoming)
    private val missed get() = string(R.string.call_type_missed)
    private val made get() = string(R.string.call_type_outgoing)

    @Test
    fun itsHistoryHoldsItsCallsAloneByDay() {
        logSeveral()
        openHistory()
        assertEquals(listOf(received, missed, made, made), kinds())
        assertTrue("${screen.texts()}", screen.texts().containsAll(listOf("Aujourd’hui", "Hier")))
        assertEquals("how long, for those answered", listOf("01:05", "00:05"), screen.texts().mapNotNull { Regex(" • (.*)").find(it)?.groupValues?.get(1) })
        assertFalse(screen.sees("04 76 00 00 02"))
    }

    @Test
    fun itsHistoryIsFilteredByKind() {
        logSeveral()
        openHistory()
        fun of(filter: Int) = screen.tap(filter).let { kinds() }
        assertEquals(listOf(missed), of(R.string.filter_missed))
        assertEquals(listOf(made, made), of(R.string.filter_outgoing))
        assertEquals(listOf(received), of(R.string.filter_incoming))
        assertEquals(4, of(R.string.filter_all).size)
        assertFalse("of no use for one person", screen.sees(R.string.nav_contacts))
    }

    @Test
    fun aKindItHasNoneOfIsSaid() {
        for (i in 0..3L) logCall(number, now - i * day)
        openHistory()
        screen.tap(R.string.filter_missed)
        assertTrue(screen.sees(R.string.call_log_no_filter_match))
    }

    @Test
    fun aCallOfItsHistoryIsCalledBack() {
        logSeveral()
        openHistory()
        screen.tap(R.string.action_call, 1)
        assertEquals(listOf("tel:$number"), placedCalls.map { it.first })
    }

    @Test
    fun callsChosenInItsHistoryAreDeleted() {
        logSeveral()
        openHistory()
        screen.hold(missed)
        screen.tap(received)
        screen.tap(received)
        screen.tap(made)
        screen.tap(R.string.content_desc_delete_selected)
        screen.tap(R.string.action_delete)
        screen.waitUntil("two calls are left") { kinds() == listOf(received, made) }
        assertEquals("another number's stays", 3, auk.calls.rows("SELECT _id FROM calls").size)
    }

    @Test
    fun leavingTheChoiceDeletesNothing() {
        logSeveral()
        openHistory()
        fun behind(label: String) = screen.lookOf(screen.placeOf(label).copy(x = 60f), 8, 8)
        val card = behind(missed)
        fun standOut() = listOf(missed, made).map { !behind(it).sameAs(card) }
        screen.hold(missed)
        assertTrue(screen.sees(R.string.content_desc_delete_selected))
        assertEquals("the one chosen stands out", listOf(true, false), standOut())
        screen.back()
        assertEquals(listOf(false, false), standOut())
        assertFalse(screen.sees(R.string.content_desc_delete_selected))
        assertEquals(4, kinds().size)
        screen.back()
        screen.waitUntil("then back leaves the page") { !screen.sees(R.string.filter_missed) }
    }

    @Test
    fun aNumberIsBlockedFromItsHistoryAndCanBeTagged() {
        logSeveral()
        openHistory()
        screen.hold(missed)
        assertTrue("${screen.texts()}", screen.sees(R.string.number_tag_add))
        screen.tap(R.string.action_block_number)
        screen.tap(R.string.action_block)
        screen.waitUntil("it is blocked") { isBlocked() }
        assertFalse("the choice is over", screen.sees(R.string.content_desc_delete_selected))
    }

    @Test
    fun onceAllDeletedItsHistorySaysItIsEmpty() {
        for (i in 0..3L) logCall(number, now - i * day)
        openHistory()
        screen.hold(received)
        for (other in 1..3) screen.tap(received, other)
        screen.tap(R.string.content_desc_delete_selected)
        screen.tap(R.string.action_delete)
        screen.waitUntil("nothing left") { screen.sees(R.string.call_log_no_history_found) }
    }

    @Test
    fun aLongHistoryGoesBackToItsTopOnAButton() {
        for (i in 0..39L) logCall(number, now - i * day, if (i == 0L) Calls.MISSED_TYPE else Calls.INCOMING_TYPE)
        openHistory()
        assertFalse(screen.sees(R.string.content_desc_scroll_to_top))
        val row = screen.placeOf(received)
        repeat(6) { screen.slide(row.copy(y = 1400f), row.copy(y = 400f)) }
        assertFalse(screen.sees(missed))
        screen.tap(R.string.content_desc_scroll_to_top)
        assertTrue(screen.sees(missed))
        screen.waitUntil("of no more use") { !screen.sees(R.string.content_desc_scroll_to_top) }
    }
}

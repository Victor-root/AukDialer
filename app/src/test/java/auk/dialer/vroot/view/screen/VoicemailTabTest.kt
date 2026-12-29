package auk.dialer.vroot.view.screen

import android.content.ContentUris
import android.media.MediaPlayer
import android.provider.VoicemailContract.Voicemails
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.leaveVoicemail
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.subscription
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
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class VoicemailTabTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val now = System.currentTimeMillis()
    private val day = 24 * 3_600_000L
    private val players = mutableListOf<MediaPlayer>()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        prefs = auk.get()
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_VOICEMAIL)
        ShadowMediaPlayer.setCreateListener { player, _ -> players += player }
    }

    private fun leave(number: String?, date: Long = now, seconds: Int = 20, vararg more: Pair<String, Any?>): Long =
        leaveVoicemail(number, date, seconds, more = more).also { id ->
            val sound = ContentUris.withAppendedId(Voicemails.CONTENT_URI, id)
            app.contentResolver.openOutputStream(sound)!!.use { it.write("voice".toByteArray()) }
            ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(app, sound), ShadowMediaPlayer.MediaInfo(seconds * 1000, 0))
        }

    private fun open(first: String) {
        screen.open()
        screen.waitUntil("the message of $first") { screen.sees(first) }
    }
    private val told = listOf("Alice Durand", "04 76 00 00 01", "04 76 00 00 02")
    private fun callers() = screen.texts().filter(told::contains)
    private fun rows(column: String) = auk.voicemails.rows("SELECT number, $column FROM voicemail WHERE deleted = 0").associate { it[0] to it[1] }
    private fun menuOf(nth: Int) = screen.tap(R.string.playback_more_options, nth)

    @Test
    fun messagesAreUnderTheirDayTheNewestFirst() {
        auk.save("Alice Durand", "0612345678")
        leave("0476000001", now - day)
        leave("0612345678", now, seconds = 65)
        leave("0476000002", now - day - 1000)
        open("Alice Durand")
        assertEquals(told, callers())
        val texts = screen.texts()
        assertTrue("$texts", texts.indexOf("Aujourd’hui") < texts.indexOf("Alice Durand") && texts.indexOf("Hier") in texts.indexOf("Alice Durand")..texts.indexOf("04 76 00 00 01"))
        assertTrue("its length: $texts", screen.tells("1") && texts.any { "·" in it })
    }

    @Test
    fun theyCanBeSorted() {
        auk.save("Alice Durand", "0612345678")
        leave("0476000001", now - 3000)
        leave("0612345678", now - 2000, more = arrayOf("is_read" to 1))
        leave("0476000002", now - 1000)
        open("Alice Durand")
        fun sortedBy(current: Int, choice: Int): List<String> {
            screen.tap(current)
            screen.tap(choice)
            screen.back()
            return callers()
        }
        screen.tap(R.string.content_desc_show_filters)
        assertEquals(listOf("04 76 00 00 01", "Alice Durand", "04 76 00 00 02"), sortedBy(R.string.call_sort_newest, R.string.call_sort_oldest))
        assertEquals(listOf("04 76 00 00 02", "04 76 00 00 01", "Alice Durand"), sortedBy(R.string.call_sort_oldest, R.string.sort_unread_first))
        assertTrue(screen.sees(R.string.sort_header_unread) && screen.sees(R.string.sort_header_heard))
        assertEquals("Alice Durand", sortedBy(R.string.sort_unread_first, R.string.voicemail_sort_name).first())
    }

    @Test
    fun aMessageIsHeardThenNoLongerNew() {
        leave("0476000001")
        open("04 76 00 00 01")
        screen.tap(R.string.playback_play)
        assertTrue(players.single().isPlaying)
        assertTrue("${screen.texts()}", screen.sees("0:20") && screen.sees(R.string.playback_pause))
        screen.waitUntil("it is marked as heard") { rows("is_read") == mapOf("0476000001" to "1") }
        screen.slideTo(12_000f)
        screen.tap(R.string.playback_pause)
        assertFalse(players.single().isPlaying)
        assertTrue("${screen.texts()}", screen.tells("0:1"))
        screen.tap(R.string.playback_route_speaker)
        assertTrue(screen.sees(R.string.playback_route_earpiece))
    }

    @Test
    fun itStopsOnceTheTabOrTheAppIsLeft() {
        leave("0476000001")
        open("04 76 00 00 01")
        screen.tap(R.string.playback_play)
        screen.tap(R.string.nav_contacts)
        screen.tap(R.string.nav_voicemail)
        assertFalse(screen.sees(R.string.playback_pause))
        screen.tap(R.string.playback_play)
        assertTrue(screen.sees(R.string.playback_pause))
        screen.leave()
        screen.comeBack()
        screen.waitUntil("the list is back") { screen.sees("04 76 00 00 01") }
        assertFalse(screen.sees(R.string.playback_pause))
    }

    @Test
    fun itsMenuCallsBackMarksOrDeletes() {
        leave("0476000001", now)
        leave("0476000002", now - 1000)
        open("04 76 00 00 01")
        menuOf(1)
        screen.tap(R.string.notif_action_call_back)
        assertEquals("tel:0476000002", placedCalls.single().first)
        fun look() = screen.lookOf(screen.placeOf("04 76 00 00 01"), 230, 40)
        val new = look()
        menuOf(0)
        screen.tap(R.string.voicemail_mark_read)
        screen.waitUntil("it is read") { rows("is_read") == mapOf("0476000001" to "1", "0476000002" to "0") }
        screen.settle()
        assertFalse("a new one stands out", new.sameAs(look()))
        menuOf(0)
        screen.tap(R.string.voicemail_mark_unread)
        screen.waitUntil("it is new again") { rows("is_read").values.toSet() == setOf("0") }
        screen.settle()
        assertTrue("and looks so", new.sameAs(look()))
        menuOf(0)
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_cancel)
        assertEquals(2, rows("is_read").size)
        menuOf(0)
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_delete)
        screen.waitUntil("it is gone") { callers() == listOf("04 76 00 00 02") }
    }

    @Test
    fun aHiddenCallerCannotBeCalledBack() {
        leave("")
        open(app.getString(R.string.label_unknown))
        menuOf(0)
        assertTrue(screen.sees(R.string.action_delete))
        assertFalse(screen.sees(R.string.notif_action_call_back))
    }

    @Test
    fun severalAreDeletedTogether() {
        leave("0476000001", now)
        leave("0476000002", now - 1000)
        leave("0612345678", now - 2000)
        open("04 76 00 00 01")
        screen.hold("04 76 00 00 01")
        assertFalse("nothing is played meanwhile", screen.sees(R.string.playback_play))
        screen.tap("04 76 00 00 02")
        screen.tap("06 12 34 56 78")
        screen.tap("04 76 00 00 02")
        assertTrue(screen.sees("2"))
        screen.back()
        assertTrue(screen.sees(R.string.playback_play))
        screen.hold("04 76 00 00 01")
        screen.tap("06 12 34 56 78")
        screen.tap(R.string.content_desc_delete_selected)
        screen.tap(R.string.action_delete)
        screen.waitUntil("one is left") { callers() == listOf("04 76 00 00 02") }
        assertFalse(screen.sees(R.string.content_desc_delete_selected))
    }

    @Test
    fun withTwoSimsEachMessageSaysOnWhichItCame() {
        setSubscriptions(subscription(1, 0, "Perso", 0xFF00FF00.toInt()), subscription(2, 1, "Boulot", 0xFF0000FF.toInt()))
        addSim("1")
        addSim("2")
        prefs.setBoolean(PreferenceManager.KEY_SIM_SHOW_NAME, true)
        leave("0476000001", more = arrayOf("subscription_id" to "2"))
        open("04 76 00 00 01")
        screen.waitUntil("its SIM") { screen.sees("Boulot") }
        assertFalse(screen.sees("Perso"))
    }

    @Test
    fun anEmptyMailboxSaysWhyAndLeadsToTheSettings() {
        screen.open()
        screen.waitUntil("it says something") { screen.texts().size > 8 }
        assertEquals(emptyList<String>(), callers())
        setDefaultDialer(false)
        screen.leave()
        screen.comeBack()
        assertTrue("${screen.texts()}", screen.sees(R.string.voicemail_needs_default_dialer_title))
    }
}

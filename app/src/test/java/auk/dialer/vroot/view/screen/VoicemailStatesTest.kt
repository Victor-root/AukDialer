package auk.dialer.vroot.view.screen

import androidx.compose.ui.geometry.Offset
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import auk.dialer.vroot.modal.data.Voicemail
import auk.dialer.vroot.modal.data.VoicemailStatus
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeVoicemails
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.copied
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the voicemail tab says when the carrier, or its mailbox, is in the way. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class VoicemailStatesTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()
    private val mailbox = FakeVoicemails()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        loadKoinModules(module { single<IVoicemailRepository> { mailbox } })
        auk.get<PreferenceManager>().setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_VOICEMAIL)
    }

    private fun message(id: Long, number: String, hasContent: Boolean = true) =
        Voicemail(id, number, System.currentTimeMillis() - id, durationSeconds = 12, isRead = false, hasContent = hasContent, sourcePackage = null, phoneAccountId = null)

    private fun openMessages(vararg messages: Voicemail) {
        mailbox.messages = messages.toList()
        screen.open()
        screen.waitUntil("the messages") { screen.sees(R.string.playback_more_options) }
    }

    private fun pullDown() = screen.slide(Offset(400f, 700f), Offset(400f, 1600f))

    @Test
    fun eachTroubleSaysWhatItIs() {
        val told = mapOf(
            VoicemailStatus.Ready to (R.string.voicemail_empty_title to R.string.voicemail_empty_description),
            VoicemailStatus.CarrierUnsupported to (R.string.voicemail_status_unsupported_title to R.string.voicemail_status_unsupported_description),
            VoicemailStatus.CarrierSettingsMissing to (R.string.voicemail_status_no_settings_title to R.string.voicemail_status_no_settings_description),
            VoicemailStatus.NotProvisioned to (R.string.voicemail_status_not_provisioned_title to R.string.voicemail_status_not_provisioned_description),
            VoicemailStatus.ActivationPending to (R.string.voicemail_status_activation_title to R.string.voicemail_status_activation_description),
            VoicemailStatus.ServiceRefused to (R.string.voicemail_status_refused_title to R.string.voicemail_status_refused_description),
            VoicemailStatus.AuthenticationRejected to (R.string.voicemail_status_auth_title to R.string.voicemail_status_auth_description),
            VoicemailStatus.ServerUnreachable to (R.string.voicemail_status_unreachable_title to R.string.voicemail_status_unreachable_description)
        )
        for ((status, texts) in told) {
            mailbox.state = status
            screen.open()
            screen.waitUntil("$status") { screen.sees(texts.first) }
            assertTrue("$status", screen.sees(texts.second))
            assertEquals("$status: what the settings can mend", status == VoicemailStatus.NotProvisioned || status == VoicemailStatus.AuthenticationRejected, screen.sees(R.string.voicemail_status_open_settings))
            assertEquals("$status: nothing to report while it is on its way", status != VoicemailStatus.ActivationPending, screen.sees(R.string.voicemail_copy_diagnostics))
        }
    }

    @Test
    fun theSettingsAreOneTapAway() {
        mailbox.state = VoicemailStatus.NotProvisioned
        screen.open()
        screen.tap(R.string.voicemail_status_open_settings)
        assertTrue("${screen.texts()}", screen.sees(R.string.settings_voicemail_number))
    }

    @Test
    fun aReportIsCopiedToBeSent() {
        mailbox.state = VoicemailStatus.ServerUnreachable
        screen.open()
        screen.tap(R.string.voicemail_copy_diagnostics)
        screen.waitUntil("the report") { copied != null }
        assertTrue("$copied", "-- Network --" in copied!!)
    }

    @Test
    fun pulledDownTheMailboxIsReadAndTheOutcomeSaid() {
        openMessages(message(1, "0476000001"))
        mailbox.sync = Result.success(0)
        pullDown()
        screen.waitUntil("nothing new is said") { screen.sees(R.string.voicemail_sync_no_new) }
        assertEquals(1, mailbox.asked.count { it == "sync" })

        openMessages(message(1, "0476000001"))
        mailbox.sync = Result.failure(IllegalStateException("no route"))
        mailbox.state = VoicemailStatus.ServerUnreachable
        pullDown()
        screen.waitUntil("why it failed is said") { screen.sees(R.string.voicemail_status_unreachable_title) }
        assertTrue("and the messages stay", screen.sees("04 76 00 00 01"))

        mailbox.state = VoicemailStatus.Ready
        openMessages(message(1, "0476000001"))
        mailbox.sync = Result.success(1)
        mailbox.messages += message(2, "0476000002")
        pullDown()
        screen.waitUntil("the new message") { screen.sees("04 76 00 00 02") }
        assertFalse(screen.sees(R.string.voicemail_sync_no_new))
    }

    @Test
    fun aMessageWhoseSoundIsNotThereIsAskedFor() {
        openMessages(message(1, "0476000001", hasContent = false))
        mailbox.offersContent = false
        screen.tap(R.string.playback_play)
        screen.waitUntil("that it cannot be had") { screen.sees(R.string.voicemail_audio_not_offered) }

        openMessages(message(2, "0476000002", hasContent = false))
        mailbox.offersContent = true
        screen.tap(R.string.playback_play)
        screen.waitUntil("that it is on its way") { screen.sees(R.string.voicemail_audio_downloading) }
        screen.waitUntil("that it never came") { screen.sees(R.string.voicemail_audio_download_failed) }
        assertFalse(screen.sees(R.string.voicemail_audio_downloading))
        assertEquals(listOf("content 1", "content 2"), mailbox.asked.filter { "content" in it })
    }

    @Test
    fun aMessageThatCannotBeDeletedComesBackAndSaysSo() {
        mailbox.undeletable += 1L
        mailbox.gate = CountDownLatch(1)
        openMessages(message(1, "0476000001"), message(2, "0476000002"))
        screen.tap(R.string.playback_more_options)
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_delete)
        screen.waitUntil("it leaves at once") { !screen.sees("04 76 00 00 01") }
        mailbox.gate!!.countDown()
        screen.waitUntil("it is back") { screen.sees("04 76 00 00 01") }
        assertTrue("${screen.texts()}", screen.sees(R.string.voicemail_delete_failed))
    }

    @Test
    fun anEmptyMailboxCanBeReadAgainToo() {
        screen.open()
        screen.waitUntil("it is empty") { screen.sees(R.string.voicemail_empty_title) }
        mailbox.messages = listOf(message(1, "0476000001"))
        pullDown()
        assertEquals(1, mailbox.asked.count { it == "sync" })
        assertTrue(screen.sees("04 76 00 00 01"))
    }
}

package auk.dialer.vroot.view.screen.settings

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.provider.VoicemailContract
import android.telephony.TelephonyManager
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.VoicemailStatus
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeVoicemails
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.copied
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class VoicemailSettingsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val mailbox = FakeVoicemails()
    private val number get() = prefs.getString(PreferenceManager.KEY_VOICEMAIL_NUMBER, "")
    private val ringtone get() = prefs.getString(PreferenceManager.KEY_VOICEMAIL_RINGTONE, null)
    private val tabHidden get() = PreferenceManager.TAB_VOICEMAIL in prefs.getHiddenBottomNavTabs()

    @Before
    fun setUp() {
        auk.setUpPhone()
        loadKoinModules(module { single<IVoicemailRepository> { mailbox } })
        prefs = auk.get()
    }

    private fun open() = screen.openSettings(SettingsPage.Voicemail)

    // Its number

    @Test
    fun theNumberComesFromTheSimUntilTyped() {
        addSim("1")
        shadowOf(app.getSystemService(TelephonyManager::class.java)).setVoiceMailNumber("888")
        open()
        assertEquals("888", number)
        screen.type(R.string.settings_voicemail_number, "123")
        assertEquals("123", number)
        open()
        assertEquals("kept", "123", number)
        screen.tap(R.string.content_desc_auto_detect_sim)
        assertEquals("888", number)
        assertTrue(screen.sees("888"))
    }

    @Test
    fun itsNumberIsCalledOrThatOfTheCarrierWithoutOne() {
        open()
        screen.tap(R.string.settings_voicemail_call_voicemail)
        screen.type(R.string.settings_voicemail_number, "123")
        screen.tap(R.string.settings_voicemail_call_voicemail)
        assertEquals(listOf("voicemail:", "tel:123"), placedCalls.map { it.first })
    }

    // Its notification

    private fun pick(sound: Uri?) {
        screen.sent()
        screen.tap(R.string.settings_voicemail_ringtone)
        screen.answer(screen.sent().single(), Activity.RESULT_OK, Intent().putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, sound))
    }
    private fun channel() = app.getSystemService(NotificationManager::class.java).notificationChannels.single { "voicemail" in it.id }

    @Test
    fun itsSoundIsChosenTakenOffOrLeftToThePhone() {
        val sound = Uri.parse("content://media/internal/audio/media/7")
        open()
        assertTrue(screen.sees(R.string.ringtone_default))
        pick(sound)
        assertEquals("$sound", ringtone)
        assertEquals(sound, channel().sound)
        pick(null)
        assertEquals("", ringtone)
        assertNull(channel().sound)
        assertTrue(screen.sees(R.string.ringtone_none))
        pick(Settings.System.DEFAULT_NOTIFICATION_URI)
        assertNull(ringtone)
        assertTrue(screen.sees(R.string.ringtone_default))
    }

    @Test
    fun givingUpTheChoiceOfASoundKeepsTheOneBefore() {
        prefs.setString(PreferenceManager.KEY_VOICEMAIL_RINGTONE, "")
        open()
        screen.sent()
        screen.tap(R.string.settings_voicemail_ringtone)
        val picker = screen.sent().single()
        assertEquals(RingtoneManager.TYPE_NOTIFICATION, picker.getIntExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, 0))
        assertTrue(picker.getBooleanExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false))
        screen.answer(picker, Activity.RESULT_CANCELED)
        assertEquals("", ringtone)
    }

    @Test
    fun itVibratesUnlessToldNotTo() {
        open()
        screen.tap(R.string.settings_voicemail_vibration)
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_VOICEMAIL_VIBRATION, true))
        assertFalse(channel().shouldVibrate())
        screen.tap(R.string.settings_voicemail_vibration)
        assertTrue(channel().shouldVibrate())
    }

    // Setting it up with the carrier

    private fun ask(thenSays: Int) {
        grant(Manifest.permission.SEND_SMS)
        screen.tap(R.string.settings_voicemail_visual_setup)
        screen.waitUntil("it is asked") { "status" in mailbox.asked }
        screen.scrollTo(thenSays)
    }
    private fun carrierAnswers(status: VoicemailStatus) {
        mailbox.state = status
        app.contentResolver.notifyChange(VoicemailContract.Status.CONTENT_URI, null)
    }

    @Test
    fun askingTheCarrierNeedsToSendAMessage() {
        shadowApp.denyPermissions(Manifest.permission.SEND_SMS)
        open()
        screen.tap(R.string.settings_voicemail_visual_setup)
        assertEquals(listOf(Manifest.permission.SEND_SMS), shadowOf(screen.activity).lastRequestedPermission.requestedPermissions.toList())
        screen.answerPermissions(false)
        screen.scrollTo(R.string.settings_voicemail_visual_setup_denied)
        assertFalse("status" in mailbox.asked)
        screen.tap(R.string.settings_voicemail_visual_setup)
        grant(Manifest.permission.SEND_SMS)
        screen.answerPermissions(true)
        screen.waitUntil("it is asked") { "status" in mailbox.asked }
        assertFalse(screen.sees(R.string.settings_voicemail_visual_setup_denied))
    }

    @Test
    fun aMailboxThatWorksBringsItsTabBack() {
        prefs.setHiddenBottomNavTabs(setOf(PreferenceManager.TAB_VOICEMAIL, PreferenceManager.TAB_RECORDINGS))
        open()
        ask(thenSays = R.string.voicemail_setup_waiting)
        assertFalse("not twice at once", screen.isEnabled(app.getString(R.string.settings_voicemail_visual_setup)))
        assertTrue("nothing is known yet", tabHidden)
        carrierAnswers(VoicemailStatus.ActivationPending)
        screen.waitUntil("it is being opened") { screen.sees(R.string.voicemail_setup_activating) }
        carrierAnswers(VoicemailStatus.Ready)
        screen.waitUntil("it works") { screen.sees(R.string.voicemail_setup_working) }
        assertEquals(setOf(PreferenceManager.TAB_RECORDINGS), prefs.getHiddenBottomNavTabs())
        assertTrue(screen.isEnabled(app.getString(R.string.settings_voicemail_visual_setup)))
    }

    @Test
    fun aRefusalIsSaidAndPutsTheTabAway() {
        mailbox.sent = false
        open()
        val refused = "${app.getString(R.string.settings_voicemail_visual_setup_failed)}. ${app.getString(R.string.voicemail_setup_tab_hidden)}"
        grant(Manifest.permission.SEND_SMS)
        screen.tap(R.string.settings_voicemail_visual_setup)
        screen.scrollTo(refused)
        assertTrue(tabHidden)
    }

    @Test
    fun theDiagnosticIsCopied() {
        open()
        screen.tap(R.string.voicemail_copy_diagnostics)
        screen.waitUntil("the report") { !copied.isNullOrEmpty() }
        assertTrue(copied!!, copied!!.lines().size > 5)
    }
}

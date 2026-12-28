package auk.dialer.vroot.view.screen.settings

import android.app.Activity
import android.content.Intent
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.fakecall.FakeCallAudio
import auk.dialer.vroot.controller.fakecall.FakeCallLauncherShortcut
import auk.dialer.vroot.controller.fakecall.FakeCalls
import auk.dialer.vroot.controller.fakecall.VolumeButtonsService
import auk.dialer.vroot.controller.fakecall.VolumeGesture
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeFolderProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.telecom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class FakeCallScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var fakeCalls: FakeCalls

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
        fakeCalls = auk.get()
        allowInBackground(true)
    }

    private fun allowInBackground(allowed: Boolean) =
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, allowed)

    @Test
    fun nothingCanBeSetBeforeTheAppMayRunInTheBackground() {
        allowInBackground(false)
        screen.openSettings(SettingsPage.FakeCall)
        for (label in listOf(R.string.fake_call_caller, R.string.fake_call_start, R.string.fake_call_gesture, R.string.fake_call_launcher)) {
            assertFalse(app.getString(label), screen.isEnabled(app.getString(label)))
        }
        screen.sent()
        screen.tap(R.string.onboarding_essentials_background)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, screen.sent().single().action)
        screen.leave()
        allowInBackground(true)
        screen.comeBack()
        assertTrue(screen.isEnabled(app.getString(R.string.fake_call_start)))
    }

    @Test
    fun theCallerIsTypedOrTakenFromTheContacts() {
        auk.save("Alice Durand", "0612345678")
        screen.openSettings(SettingsPage.FakeCall)
        assertTrue(screen.sees(R.string.label_unknown_number))
        screen.tap(R.string.fake_call_caller)
        screen.type(R.string.fake_call_caller_name, "Le bureau")
        screen.type(R.string.fake_call_caller_number, "0476000001")
        screen.tap(R.string.action_cancel)
        assertEquals("" to "", fakeCalls.callerName to fakeCalls.callerNumber)
        screen.tap(R.string.fake_call_caller)
        screen.type(R.string.fake_call_caller_name, "Le bureau")
        screen.type(R.string.fake_call_caller_number, "0476000001")
        screen.tap(R.string.action_save)
        assertEquals("Le bureau" to "0476000001", fakeCalls.callerName to fakeCalls.callerNumber)
        assertTrue("${screen.texts()}", screen.sees("Le bureau · 04 76 00 00 01"))
        screen.tap(R.string.fake_call_caller)
        screen.tap(R.string.fake_call_choose_contact)
        screen.tap("Alice Durand")
        screen.tap(R.string.action_save)
        assertEquals("Alice Durand" to "0612345678", fakeCalls.callerName to fakeCalls.callerNumber)
    }

    @Test
    fun itIsStartedAfterTheTimeChosenAndCanBeCalledOff() {
        screen.openSettings(SettingsPage.FakeCall)
        assertTrue("${screen.texts()}", screen.sees("Dans 10 secondes"))
        screen.tap(R.string.fake_call_delay)
        for (time in listOf("10 secondes", "30 secondes", "1 minute", "15 minutes", "1 heure")) screen.scrollTo(time)
        screen.tap("5 minutes")
        assertEquals(300, fakeCalls.delaySeconds)
        assertTrue("${screen.texts()}", screen.sees("Dans 5 minutes"))
        screen.tap(R.string.fake_call_start)
        assertNotNull(fakeCalls.scheduledAt)
        assertEquals("not yet", 0, shadowOf(telecom).allIncomingCalls.size)
        screen.tap(R.string.fake_call_cancel)
        assertNull(fakeCalls.scheduledAt)
        assertTrue(screen.sees(R.string.fake_call_start))
        screen.tap(R.string.fake_call_delay)
        screen.tap(R.string.fake_call_now)
        screen.tap(R.string.fake_call_start)
        assertEquals("at once", 1, shadowOf(telecom).allIncomingCalls.size)
    }

    @Test
    fun aRecordingCanBeHeardDuringTheCall() {
        val audio = auk.get<FakeCallAudio>()
        val phone = FakeFolderProvider.install()
        phone.file("voix.mp3").writeText("sound")
        screen.openSettings(SettingsPage.FakeCall)
        assertFalse("nothing to repeat", screen.sees(R.string.fake_call_repeat))
        screen.tap(R.string.fake_call_audio)
        screen.answer(screen.sent().last(), Activity.RESULT_OK, Intent().setData(DocumentsContract.buildDocumentUriUsingTree(phone.address, "voix.mp3")))
        screen.waitUntil("the page says so") { screen.sees("voix.mp3") }
        assertEquals("sound", audio.file!!.readText())
        assertTrue(screen.isOn(R.string.fake_call_repeat))
        screen.tap(R.string.fake_call_repeat)
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_FAKE_CALL_REPEAT, true))
        screen.tap(R.string.fake_call_audio_remove)
        assertNull(audio.name)
        assertTrue(screen.sees(R.string.fake_call_audio_none))
        assertFalse(screen.sees(R.string.fake_call_repeat))
    }

    @Test
    fun aGestureOfTheVolumeButtonsNeedsItsServiceOn() {
        screen.openSettings(SettingsPage.FakeCall)
        assertFalse(screen.sees(R.string.fake_call_turn_on))
        screen.tap(R.string.fake_call_gesture)
        screen.tap(R.string.fake_call_gesture_up_held)
        assertEquals(VolumeGesture.UpHeld, VolumeButtonsService.gesture(prefs))
        assertTrue("the service is off", screen.sees(R.string.fake_call_turn_on))
        screen.sent()
        screen.tap(R.string.fake_call_turn_on)
        assertTrue(screen.sent().single().action!!.contains("ACCESSIBILITY"))
        screen.tap(R.string.fake_call_gesture)
        screen.tap(R.string.fake_call_gesture_none)
        assertFalse(screen.sees(R.string.fake_call_turn_on))
    }

    @Test
    @Config(sdk = [30])
    fun beforeAndroid13ItSaysHowToAddTheTileByHand() {
        screen.openSettings(SettingsPage.FakeCall)
        screen.tap(R.string.fake_call_tile)
        assertEquals(app.getString(R.string.fake_call_tile_manual), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theShortcutOfBothButtonsIsExplained() {
        screen.openSettings(SettingsPage.FakeCall)
        screen.tap(R.string.fake_call_gesture)
        screen.tap(R.string.fake_call_gesture_both_held)
        val help = app.getString(R.string.fake_call_turn_on_both, app.getString(R.string.fake_call_service_label), app.getString(R.string.fake_call_title))
        assertTrue("${screen.texts()}", screen.sees(help))
    }

    @Test
    fun aShortcutCanBePutAmongTheApps() {
        screen.openSettings(SettingsPage.FakeCall)
        assertFalse(screen.isOn(R.string.fake_call_launcher))
        screen.tap(R.string.fake_call_launcher)
        assertTrue(FakeCallLauncherShortcut.isOn(app))
        assertTrue(screen.isOn(R.string.fake_call_launcher))
        screen.tap(R.string.fake_call_launcher)
        assertFalse(FakeCallLauncherShortcut.isOn(app))
    }
}

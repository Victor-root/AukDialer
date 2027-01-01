package auk.dialer.vroot.controller

import android.Manifest
import android.media.MediaRecorder.AudioSource
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeRecorder
import auk.dialer.vroot.testing.FakeShizuku
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.openWelcome
import auk.dialer.vroot.testing.setUpFirstStart
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.view.screen.settings.SettingsPage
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
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** What the app does through Shizuku: both sides of a call recorded, the phone's own numbers read. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi", shadows = [FakeShizuku::class, FakeRecorder::class], instrumentedPackages = ["rikka.shizuku"])
class ShizukuTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val service get() = FakeShizuku.service
    private val callLine = "start ${AudioSource.VOICE_CALL}"

    @Before
    fun setUp() {
        ShizukuBridge.refresh()
        FakeShizuku.forget()
        FakeRecorder.forget()
        auk.setUpPhone()
        prefs = auk.get()
    }

    @After
    fun tearDown() {
        CallRecorder.stop(app)
        FakeShizuku.forget()
    }

    private fun status() = ShizukuBridge.run { refresh(); status.value }
    private fun allow() { FakeShizuku.start(); FakeShizuku.isAllowed = true }

    @Test
    fun whatItCanDoFollowsWhatItIsAllowed() {
        assertEquals(ShizukuBridge.Status.Unavailable, status())
        FakeShizuku.start()
        assertEquals("it says so by itself", ShizukuBridge.Status.NeedsPermission, ShizukuBridge.status.value)
        FakeShizuku.isRefusedForGood = true
        assertEquals(ShizukuBridge.Status.Denied, status())
        FakeShizuku.isAllowed = true
        assertEquals(ShizukuBridge.Status.Ready, status())
        FakeShizuku.release = 12
        assertEquals("too old", ShizukuBridge.Status.Unavailable, status())
        FakeShizuku.release = 13
        assertEquals(ShizukuBridge.Status.Ready, status())
        FakeShizuku.stop()
        assertEquals("it says so by itself", ShizukuBridge.Status.Unavailable, ShizukuBridge.status.value)
    }

    // Recording

    private fun record() {
        CallRecorder.start(app, "Alice")
        auk.waitUntil("it records, or has given up") { !CallRecorder.isStarting.value }
    }

    @Test
    fun theCallItselfIsRecordedWhenShizukuIsThere() {
        allow()
        record()
        assertTrue(CallRecorder.isRecording.value)
        assertEquals(listOf(callLine), service.asked)
        assertEquals("the call", CallRecorder.stop(app)!!.readText())
        assertEquals(listOf(callLine, "stop"), service.asked)
        assertTrue("not through the microphone", FakeRecorder.tried.isEmpty())
    }

    @Test
    fun itNeedsNoMicrophoneOfItsOwn() {
        shadowApp.denyPermissions(Manifest.permission.RECORD_AUDIO)
        assertFalse(CallRecorder.canStart(app))
        allow()
        record()
        assertTrue(CallRecorder.isRecording.value)
    }

    @Test
    fun aSilentOrRefusedLineGivesWayToTheMicrophone() {
        allow()
        service.loudness = 0
        record()
        assertEquals("closed, then left", listOf(callLine, "stop"), service.asked)
        assertEquals(AudioSource.MIC, FakeRecorder.tried.last())
        assertEquals("audio of ${AudioSource.MIC}", CallRecorder.stop(app)!!.readText())
        FakeRecorder.forget()
        service.refuses = true
        record()
        assertEquals("audio of ${AudioSource.MIC}", CallRecorder.stop(app)!!.readText())
    }

    @Test
    fun aMutedCallDoesNotAskForShizukuWhenItIsThere() {
        allow()
        service.loudness = 0
        FakeRecorder.loudness[AudioSource.MIC] = 0
        record()
        assertNull(CallRecorder.stop(app))
        assertEquals(app.getString(R.string.call_recording_no_sound), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun whatItRunsServesSeveralCallsAndIsStartedAgainOnceGone() {
        allow()
        repeat(2) { record(); CallRecorder.stop(app) }
        assertEquals(1, FakeShizuku.timesStarted)
        FakeShizuku.endService()
        record()
        assertEquals(2, FakeShizuku.timesStarted)
        CallRecorder.stop(app)
        FakeShizuku.stop()
        FakeShizuku.start()
        record()
        assertEquals("Shizuku itself was started again", 3, FakeShizuku.timesStarted)
    }

    @Test
    fun aServiceThatNeverComesDoesNotHoldTheRecording() {
        allow()
        FakeShizuku.starts = false
        record()
        assertEquals(1, FakeShizuku.timesStarted)
        assertTrue(CallRecorder.isRecording.value)
        assertEquals("audio of ${AudioSource.MIC}", CallRecorder.stop(app)!!.readText())
    }

    // Asking for it

    @Test
    fun theSettingsAskForItsPermission() {
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        FakeShizuku.start()
        screen.openSettings(SettingsPage.Recording)
        screen.sent()
        assertTrue(screen.sees(R.string.settings_call_recording_shizuku_needs_permission))
        screen.tap(R.string.settings_call_recording_shizuku)
        assertEquals(1, FakeShizuku.timesAsked)
        FakeShizuku.isRefusedForGood = true
        FakeShizuku.answer(false)
        screen.settle()
        assertTrue(screen.sees(R.string.settings_call_recording_shizuku_denied))
        screen.tap(R.string.settings_call_recording_shizuku)
        assertEquals("only Shizuku itself can allow it now", 1, FakeShizuku.timesAsked)
        assertEquals("shizuku.rikka.app", screen.sent().single().data!!.host)
        FakeShizuku.answer(true)
        screen.settle()
        assertTrue(screen.sees(R.string.settings_call_recording_shizuku_ready))
    }

    @Test
    fun theFirstStartWaitsForItsAnswer() {
        auk.setUpFirstStart()
        FakeShizuku.start()
        screen.openWelcome(R.string.onboarding_options_title)
        fun recording() = prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING, false)
        screen.tap(R.string.settings_call_recording)
        assertTrue(screen.sees(R.string.onboarding_options_recording_asking))
        FakeShizuku.answer(true, code = 7)
        screen.settle()
        assertTrue("the answer to something else", screen.sees(R.string.onboarding_options_recording_asking))
        FakeShizuku.answer(false)
        screen.settle()
        assertTrue(screen.sees(R.string.onboarding_options_recording_denied))
        assertFalse(recording())
        screen.tap(R.string.settings_call_recording)
        FakeShizuku.answer(true)
        screen.settle()
        assertTrue(screen.sees(R.string.onboarding_options_recording_ready))
        assertTrue(recording() && screen.isOn(R.string.settings_call_recording))
    }

    // The phone's own numbers

    private fun askForImei() {
        screen.open()
        screen.sent()
        screen.tap(R.string.content_desc_dialpad)
        listOf("*", "#", "0", "6", "#").forEach(screen::tap)
    }

    @Test
    fun theImeisAreShownByTheDialpad() {
        allow()
        askForImei()
        screen.waitUntil("the numbers") { screen.tells("356938035643809") }
        assertTrue("one for each SIM", screen.tells("356938035643817"))
        assertTrue("and Android's own page stays closed", screen.sent().isEmpty())
        screen.back()
        assertFalse(screen.tells("356938035643809"))
        assertTrue(screen.sees(R.string.dialpad_start_dialing))
    }

    @Test
    fun aPhoneThatKeepsItsImeiShowsAndroidsOwnPage() {
        allow()
        service.imeis = emptyArray()
        askForImei()
        screen.waitUntil("Android's page") { screen.sent().isNotEmpty() }
        assertNull(screen.texts().firstOrNull { "3569" in it })
    }
}

package auk.dialer.vroot.view.screen

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import androidx.compose.ui.geometry.Offset
import auk.dialer.vroot.DialpadActivity
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.CallRecorder
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeRecorder
import auk.dialer.vroot.testing.FakeTelecom
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowToast

/** The screen of a call, from the ringing to the end. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi", shadows = [FakeRecorder::class])
class CallScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var phone: FakeTelecom
    private val swipeAcross = 0
    private val buttons = 1
    private val swipeAlong = 2
    private val swipeUp = 3

    @Before
    fun setUp() {
        setAndroidClockToNow()
        FakeRecorder.forget()
        auk.setUpPhone()
        prefs = auk.get()
        phone = auk.phone
    }

    private fun openCall() {
        screen.open(CallActivity::class.java)
        phone.asked.clear()
    }
    private fun ring(number: String? = "0476000001", style: Int = swipeAcross): Call {
        prefs.setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, style)
        return phone.rings(number).also { openCall() }
    }
    private fun talk(number: String = "0476000001"): Call {
        val call = phone.talksTo(number)
        phone.hear(CallAudioState.ROUTE_EARPIECE)
        openCall()
        return call
    }
    private fun string(id: Int) = app.getString(id)
    /** Seen from its handle, in the middle, the word [label] is where the finger goes. */
    private fun slideTo(label: Int, share: Float = 1f) {
        val handle = (screen.placeOf(R.string.action_answer) + screen.placeOf(R.string.action_decline)) / 2f
        screen.slide(handle, handle + (screen.placeOf(label) - handle) * share)
    }

    // Who calls

    @Test
    fun aContactIsNamedWithTheirNumberAndCompany() {
        auk.save(Contact(id = "", name = "Alice Durand", phoneNumbers = listOf("0612345678"), company = "Acme"))
        ring("+33612345678")
        screen.waitUntil("her name") { screen.sees("Alice Durand") }
        assertTrue("${screen.texts()}", screen.texts().containsAll(listOf("Acme", "06 12 34 56 78", string(R.string.call_status_incoming))))
    }

    @Test
    fun aLongNameIsWrittenSmallerRatherThanCut() {
        val names = listOf("Maximilienne-Alexandrine", "Établissements Wolfeschlegelsteinhausenberger", "Service après-vente des Établissements Durand et Associés du Dauphiné")
        for ((index, name) in names.withIndex()) {
            auk.save(name, "047600001$index")
            val call = ring("047600001$index")
            screen.waitUntil(name) { screen.sees(name) }
            screen.settle()
            assertEquals(emptyList<String>(), screen.cutTexts() + screen.brokenWords())
            phone.end(call)
        }
    }

    @Test
    fun aNumberIsShownOnceWithItsTag() {
        auk.get<NumberTagStore>().set("0476000001", "Livreur", null, null)
        ring()
        screen.waitUntil("the tag") { screen.sees("Livreur") }
        assertEquals("${screen.texts()}", 1, screen.texts().count { it == "04 76 00 00 01" })
    }

    @Test
    fun aHiddenNumberCannotBeWrittenTo() {
        phone.add(phone.call(null, presentation = TelecomManager.PRESENTATION_RESTRICTED))
        openCall()
        assertTrue("${screen.texts()}", screen.sees("Numéro masqué"))
        assertFalse(screen.sees(R.string.action_message))
    }

    @Test
    fun aForwardedCallSaysFromWhomByNameWhenKnown() {
        auk.save("Bureau", "0476000009")
        val call = ring()
        phone.forward(call, "0476000009")
        screen.waitUntil("where from") { screen.tells(app.getString(R.string.call_forwarded_from, "Bureau")) }
    }

    @Test
    fun aForwardedCallSaysSoEvenWithoutSayingFromWhom() {
        val call = ring()
        assertFalse(screen.tells(string(R.string.call_forwarded)))
        phone.networkEvent(call, CallService.EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION, Bundle().apply {
            putInt(CallService.EXTRA_NOTIFICATION_TYPE, 1)
            putInt(CallService.EXTRA_NOTIFICATION_CODE, 0)
        })
        screen.waitUntil("it said") { screen.tells(string(R.string.call_forwarded)) }
    }

    @Test
    fun withTwoSimsTheOneRungIsShown() {
        setSubscriptions(subscription(1, 0, "Perso", 0xFF00FF00.toInt()), subscription(2, 1, "Travail", 0xFF0000FF.toInt()))
        prefs.setBoolean(PreferenceManager.KEY_SIM_SHOW_NAME, true)
        phone.rings("0476000001", addSim("2"))
        openCall()
        assertTrue("${screen.texts()}", screen.sees("Travail"))
        assertFalse(screen.sees("Perso"))
    }

    // Answering

    /** Slides to each word with [style], halfway first. */
    private fun slides(style: Int) {
        for ((word, request) in listOf(R.string.action_answer to "answerCall", R.string.action_decline to "rejectCallWithReason")) {
            val call = ring(style = style)
            slideTo(word, 0.4f)
            assertEquals("let go halfway, nothing", emptyList<String>(), phone.asked)
            slideTo(word)
            assertEquals(request, phone.asked.single().substringBefore(' '))
            phone.end(call)
        }
    }

    @Test
    fun slidingToOneSideAnswersToTheOtherDeclines() = slides(swipeAcross)

    @Test
    fun slidingUpAnswersDownDeclines() = slides(swipeUp)

    @Test
    fun slidingAlongTheTrackAnswers() {
        ring(style = swipeAlong)
        val word = screen.placeOf(R.string.slide_to_answer)
        val start = Offset(100f, word.y)
        screen.slide(start, Offset(word.x, word.y))
        assertEquals("let go halfway, nothing", emptyList<String>(), phone.asked)
        screen.slide(start, Offset(word.x * 2, word.y))
        screen.tap(R.string.action_decline)
        assertEquals(listOf("answerCall 1 0", "rejectCallWithReason 1 1"), phone.asked)
    }

    @Test
    fun theButtonsAnswerAndDecline() {
        ring(style = buttons)
        screen.tap(R.string.action_answer)
        screen.tap(R.string.action_decline)
        assertEquals(listOf("answerCall 1 0", "rejectCallWithReason 1 1"), phone.asked)
    }

    @Test
    fun writingInsteadDeclinesFirst() {
        for (style in listOf(swipeAcross, swipeAlong)) {
            val call = ring(style = style)
            screen.sent()
            screen.tap(R.string.action_message)
            assertTrue("${phone.asked}", phone.asked.single().startsWith("rejectCall"))
            assertEquals("smsto:0476000001", screen.sent().single().dataString)
            phone.end(call)
        }
    }

    // A second call

    @Test
    fun aSecondCallOffersToHoldTheFirstOrEndIt() {
        auk.save("Alice", "0612345678")
        phone.talksTo("0612345678")
        phone.rings("0476000001")
        openCall()
        screen.waitUntil("the first call") { screen.sees("Alice") }
        assertTrue("${screen.texts()}", screen.sees(R.string.call_status_active))
        screen.tap(R.string.call_waiting_answer_hold)
        assertEquals(listOf("holdCall 1", "answerCall 2 0"), phone.asked)
        phone.asked.clear()
        screen.tap(R.string.call_waiting_end_and_answer)
        assertEquals(listOf("disconnectCall 1", "answerCall 2 0"), phone.asked)
        phone.asked.clear()
        screen.tap(R.string.action_decline)
        assertEquals(listOf("rejectCallWithReason 2 1"), phone.asked)
    }

    @Test
    fun theCallOnHoldIsTakenBackByATouch() {
        val first = phone.talksTo("0612345678")
        phone.move(first, Call.STATE_HOLDING)
        phone.talksTo("0476000001")
        openCall()
        assertTrue("${screen.texts()}", screen.sees("06 12 34 56 78") && screen.sees(R.string.call_status_on_hold))
        screen.tap("06 12 34 56 78")
        assertEquals(listOf("holdCall 2", "unholdCall 1"), phone.asked)
        phone.asked.clear()
        screen.tap(R.string.action_end)
        assertEquals("the one on hold ends from its own card", listOf("disconnectCall 1"), phone.asked)
    }

    // During the call

    @Test
    fun theButtonsAskWhatTheySay() {
        talk()
        screen.tap(R.string.action_mute)
        phone.hear(CallAudioState.ROUTE_EARPIECE, muted = true)
        screen.tap(R.string.action_mute)
        screen.tap(R.string.audio_route_handset)
        screen.tap(R.string.action_hold)
        screen.tap(R.string.action_end_call)
        assertEquals(listOf("mute true", "mute false", "setAudioRoute ${CallAudioState.ROUTE_SPEAKER} null", "holdCall 1", "disconnectCall 1"), phone.asked)
    }

    @Test
    fun aCallOnHoldIsResumed() {
        val call = talk()
        phone.move(call, Call.STATE_HOLDING)
        screen.settle()
        assertTrue(screen.sees(R.string.call_status_on_hold))
        screen.tap(R.string.action_resume)
        assertEquals(listOf("unholdCall 1"), phone.asked)
    }

    @Test
    fun theButtonsCanSayWhatAPressDoes() {
        prefs.setCallButtonsShowAction(true)
        talk()
        screen.tap(R.string.audio_route_speaker)
        assertEquals("setAudioRoute ${CallAudioState.ROUTE_SPEAKER} null", phone.asked.single())
        phone.hear(CallAudioState.ROUTE_SPEAKER, muted = true)
        screen.settle()
        assertTrue("${screen.texts()}", screen.sees(R.string.audio_route_handset) && screen.sees(R.string.action_unmute))
    }

    @Test
    fun theButtonsComeInTheOrderChosen() {
        prefs.setCallButtonOrder(CallButton.Default.reversed())
        talk()
        val shown = listOf(R.string.audio_route_handset, R.string.action_keypad, R.string.action_mute, R.string.action_hold, R.string.action_message, R.string.action_add_call).map(::string)
        assertEquals(shown, screen.texts().filter { it in shown })
    }

    @Test
    fun withBluetoothTheSoundIsChosenInAList() {
        phone.talksTo("0476000001")
        phone.hear(CallAudioState.ROUTE_BLUETOOTH, supported = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH)
        openCall()
        screen.tap(R.string.audio_route_bluetooth)
        assertTrue(screen.sees(R.string.audio_output_title))
        assertFalse("no headset plugged in", screen.sees(R.string.audio_route_headset))
        screen.tap(R.string.audio_route_speaker)
        assertEquals(listOf("setAudioRoute ${CallAudioState.ROUTE_SPEAKER} null"), phone.asked)
        assertFalse(screen.sees(R.string.audio_output_title))
        phone.asked.clear()
        phone.hear(CallAudioState.ROUTE_WIRED_HEADSET, supported = CallAudioState.ROUTE_WIRED_HEADSET or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH)
        screen.tap(R.string.audio_route_headset)
        assertFalse("the headset takes its place", screen.sees(R.string.audio_route_handset))
        assertTrue(screen.sees(R.string.audio_route_headset))
        screen.tap(R.string.audio_route_bluetooth)
        assertEquals(listOf("setAudioRoute ${CallAudioState.ROUTE_BLUETOOTH} null"), phone.asked)
    }

    @Test
    fun theKeypadPlaysEachKeyAndKeepsWhatWasTyped() {
        talk()
        screen.tap(R.string.action_keypad)
        for (key in "12#") screen.tap(app.getString(R.string.callkp_digit_desc, key.toString()))
        assertEquals(listOf("1", "2", "#").flatMap { listOf("playDtmfTone 1 $it", "stopDtmfTone 1") }, phone.asked)
        assertTrue("${screen.texts()}", screen.sees(app.getString(R.string.callkp_entered_desc, "12#")))
        screen.tap(R.string.content_desc_backspace)
        assertTrue(screen.sees(app.getString(R.string.callkp_entered_desc, "12")))
        screen.back()
        assertFalse(screen.sees(R.string.content_desc_backspace))
        assertFalse("back closes the keypad alone", screen.activity.isFinishing)
        screen.tap(R.string.action_keypad)
        assertTrue("still there", screen.sees(app.getString(R.string.callkp_entered_desc, "12")))
    }

    @Test
    fun anotherCallIsAddedFromTheAppsDialpad() {
        talk()
        screen.sent()
        screen.tap(R.string.action_add_call)
        val dial = screen.sent().single()
        assertEquals(DialpadActivity::class.java.name, dial.component?.className)
        assertEquals(Intent.ACTION_DIAL, dial.action)
        assertTrue("in a task of its own", dial.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals("the first call is left to Telecom", emptyList<String>(), phone.asked)
    }

    @Test
    fun aMessageCanBeWrittenDuringTheCall() {
        talk()
        screen.sent()
        screen.tap(R.string.action_message)
        assertEquals("smsto:0476000001", screen.sent().single().dataString)
        assertEquals(emptyList<String>(), phone.asked)
    }

    @Test
    fun theCallIsRecordedThenNot() {
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        talk()
        assertFalse(screen.sees(R.string.action_message))
        screen.tap(R.string.action_record)
        screen.waitUntil("it records") { screen.sees(R.string.call_recording_in_progress) }
        screen.tap(R.string.action_stop_recording)
        screen.waitUntil("no more") { !CallRecorder.isRecording.value && screen.sees(R.string.action_record) }
    }

    @Test
    fun recordingAsksForTheMicrophone() {
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        shadowApp.denyPermissions(Manifest.permission.RECORD_AUDIO)
        talk()
        screen.tap(R.string.action_record)
        screen.answerPermissions(granted = false)
        assertEquals(string(R.string.call_recording_microphone_denied), ShadowToast.getTextOfLatestToast())
        assertFalse(CallRecorder.isRecording.value)
        screen.tap(R.string.action_record)
        shadowApp.grantPermissions(Manifest.permission.RECORD_AUDIO)
        screen.answerPermissions(granted = true)
        screen.waitUntil("it records") { screen.sees(R.string.call_recording_in_progress) }
        assertTrue(CallRecorder.isRecording.value)
    }

    @Test
    fun aCallThatGoesOutSaysWhereItStands() {
        val call = phone.add(phone.call("0476000001", Call.STATE_CONNECTING))
        openCall()
        for ((state, words) in listOf(
            Call.STATE_CONNECTING to R.string.call_status_connecting, Call.STATE_DIALING to R.string.call_status_calling,
            Call.STATE_ACTIVE to null, Call.STATE_HOLDING to R.string.call_status_on_hold
        )) {
            phone.move(call, state)
            screen.settle()
            if (words == null) assertTrue("${screen.texts()}", screen.texts().any { Regex("\\d\\d:\\d\\d").matches(it) })
            else assertTrue("${screen.texts()}", screen.sees(words))
        }
    }

    @Test
    fun theTimeOfTheCallRunsFromItsStart() {
        val call = phone.talksTo("0476000001")
        openCall()
        Thread.sleep(1100)
        screen.settle()
        val shown = screen.texts().single { Regex("\\d\\d:\\d\\d").matches(it) }
        val elapsed = (System.currentTimeMillis() - call.details.connectTimeMillis) / 1000
        assertTrue("$shown after $elapsed s", shown.substring(3).toLong() in 1..elapsed)
        assertEquals("01:05", formatDuration(65))
        assertEquals("61:01", formatDuration(3661))
    }

    // The end, and the screen itself

    @Test
    fun onceOverNothingIsLeftToPressAndTheScreenCloses() {
        val call = talk()
        phone.move(call, Call.STATE_DISCONNECTED)
        assertTrue("${screen.texts()}", screen.sees(R.string.call_status_ended))
        assertFalse(screen.sees(R.string.action_end_call) || screen.sees(R.string.action_hold))
        assertFalse("long enough to read it", screen.activity.isFinishing)
        phone.remove(call)
        screen.waitUntil("the screen closes") { screen.activity.isFinishing }
    }

    @Test
    fun openedWithoutACallItClosesAtOnce() {
        screen.open(CallActivity::class.java)
        assertTrue(screen.activity.isFinishing)
    }

    @Test
    fun theScreenStaysOnUnlessToldOtherwise() {
        fun staysOn() = screen.activity.window.attributes.flags and FLAG_KEEP_SCREEN_ON != 0
        talk()
        assertTrue(staysOn())
        prefs.setBoolean(PreferenceManager.KEY_KEEP_SCREEN_ON, false)
        screen.settle()
        assertFalse(staysOn())
    }

    @Test
    fun theScreenTurnsOffAtTheEarAlone() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, true)
        fun nearTheEar() = ShadowPowerManager.getLatestWakeLock()?.isHeld == true
        phone.rings("0476000001").also { call ->
            openCall()
            assertFalse("not while it rings", nearTheEar())
            phone.move(call, Call.STATE_ACTIVE)
        }
        phone.hear(CallAudioState.ROUTE_EARPIECE)
        screen.settle()
        assertTrue(nearTheEar())
        phone.hear(CallAudioState.ROUTE_SPEAKER)
        screen.settle()
        assertFalse("on the speaker the screen stays on", nearTheEar())
    }

    @Test
    fun theAppKnowsWhetherItsCallIsOnTheScreen() {
        talk()
        assertTrue(CallService.isActivityVisible.value)
        screen.leave()
        assertFalse(CallService.isActivityVisible.value)
        screen.comeBack()
        assertTrue(CallService.isActivityVisible.value)
    }

    @Test
    @Config(qualifiers = "fr-rFR-w891dp-h411dp-land-xhdpi")
    fun lyingDownEverythingIsStillThere() {
        talk()
        for (label in listOf(R.string.action_add_call, R.string.action_message, R.string.action_hold, R.string.action_mute, R.string.action_keypad, R.string.audio_route_handset, R.string.action_end_call)) screen.scrollTo(label)
        screen.tap(R.string.action_keypad)
        screen.tap(app.getString(R.string.callkp_digit_desc, "5"))
        screen.tap(R.string.action_end_call)
        assertEquals(listOf("playDtmfTone 1 5", "stopDtmfTone 1", "disconnectCall 1"), phone.asked)
    }

    @Test
    fun inScreenshotsNobodyIsNamed() {
        auk.save("Alice Durand", "0612345678")
        prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, true)
        ring("0612345678")
        repeat(5) { screen.settle() }
        assertFalse("${screen.texts()}", screen.tells("Alice") || screen.tells("Durand") || screen.tells("06 12 34 56 78"))
    }
}

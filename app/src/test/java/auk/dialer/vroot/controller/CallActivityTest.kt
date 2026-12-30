package auk.dialer.vroot.controller

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.os.VibrationEffect
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.KeyEvent
import android.view.WindowInsetsController
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.vibrator
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeTelecom
import auk.dialer.vroot.testing.JournalRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import kotlinx.coroutines.runBlocking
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

/** The window of a call: over the lock screen, lit, felt, and with whoever calls. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class CallActivityTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val journal = JournalRule()
    @get:Rule(order = 2) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var phone: FakeTelecom
    private val window get() = shadowOf(screen.activity)

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        prefs = auk.get()
        phone = auk.phone
    }

    private fun open() = screen.open(CallActivity::class.java)

    // Over the lock screen

    @Test
    fun itShowsOverTheLockScreenAndLightsIt() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        val call = phone.rings("0476000001")
        open()
        assertTrue(window.showWhenLocked && window.turnScreenOn)
        phone.end(call)
        screen.waitUntil("it closes") { screen.activity.isFinishing }
        assertFalse("the phone locks again behind it", window.showWhenLocked || window.turnScreenOn)
    }

    @Test
    fun aLateTouchOnANotificationDoesNotLightThePhone() {
        open()
        assertTrue(screen.activity.isFinishing)
        assertFalse(window.showWhenLocked || window.turnScreenOn)
    }

    @Test
    fun aRingingScreenLeftInTheBackgroundClosesWhenTheCallerGivesUp() {
        val call = phone.rings("0476000001")
        open()
        screen.leave()
        assertFalse(screen.activity.isFinishing)
        phone.end(call)
        screen.waitUntil("the background call screen closes") { screen.activity.isFinishing }
    }

    @Test
    fun backLeavesItWithoutClosingItAsLongAsTheCallLasts() {
        val call = phone.rings("0476000001")
        open()
        for (state in listOf(Call.STATE_RINGING, Call.STATE_ACTIVE, Call.STATE_HOLDING)) {
            phone.move(call, state)
            screen.settle()
            screen.back()
            assertFalse("$state", screen.activity.isFinishing)
        }
        phone.end(call)
        screen.waitUntil("it closes with the call") { screen.activity.isFinishing }
    }

    @Test
    fun anotherCallComingAsItClosesKeepsIt() {
        val first = phone.talksTo("0476000001")
        open()
        phone.end(first)
        phone.rings("0476000002")
        screen.settle()
        screen.settle()
        assertFalse(screen.activity.isFinishing)
        assertTrue("${screen.texts()}", screen.tells("04 76 00 00 02"))
        screen.reopen(Intent(app, CallActivity::class.java))
        assertTrue(window.showWhenLocked)
    }

    // Volume up

    /** Gives the screen a part of a press of [key], and says whether it kept it. */
    private fun press(action: Int, key: Int = KeyEvent.KEYCODE_VOLUME_UP, downAt: Long = SystemClock.uptimeMillis(), flags: Int = 0): Boolean =
        screen.activity.dispatchKeyEvent(KeyEvent(downAt, SystemClock.uptimeMillis(), action, key, 0, 0, 0, 0, flags)).also { screen.settle() }

    private fun ringsInFront(): Call = phone.rings("0476000001").also {
        open()
        screen.activity.onWindowFocusChanged(true)
        screen.settle()
    }

    @Test
    fun volumeUpAnswersWhenAskedTo() {
        prefs.setBoolean(PreferenceManager.KEY_ANSWER_WITH_VOLUME_UP, true)
        val call = ringsInFront()
        assertFalse("volume down is Android's", press(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN))
        assertTrue(press(KeyEvent.ACTION_DOWN))
        assertEquals("not before it is let go", emptyList<String>(), phone.asked)
        assertTrue(press(KeyEvent.ACTION_UP))
        assertEquals(1, phone.asked.count { it.startsWith("answerCall") })
        phone.move(call, Call.STATE_ACTIVE)
        assertFalse("then it is for the volume", press(KeyEvent.ACTION_UP))
    }

    @Test
    fun volumeUpDoesNotAnswerByAccident() {
        val early = SystemClock.uptimeMillis()
        SystemClock.sleep(100)
        ringsInFront()
        press(KeyEvent.ACTION_UP)
        assertEquals("without the setting", emptyList<String>(), phone.asked)
        prefs.setBoolean(PreferenceManager.KEY_ANSWER_WITH_VOLUME_UP, true)
        press(KeyEvent.ACTION_UP, downAt = early)
        assertEquals("held since before it rang", emptyList<String>(), phone.asked)
        press(KeyEvent.ACTION_UP, flags = KeyEvent.FLAG_CANCELED)
        assertEquals("a press given up", emptyList<String>(), phone.asked)
    }

    @Test
    fun duringACallVolumeUpIsForItsVolume() {
        prefs.setBoolean(PreferenceManager.KEY_ANSWER_WITH_VOLUME_UP, true)
        phone.talksTo("0476000002")
        ringsInFront()
        assertFalse(press(KeyEvent.ACTION_UP))
        assertEquals(emptyList<String>(), phone.asked)
    }

    // Felt

    private fun isFelt(during: () -> Unit): Boolean {
        val felt = shadowOf(app.vibrator)
        felt.setHasVibrator(true)
        app.vibrator.vibrate(VibrationEffect.createOneShot(1, 1))
        val before = felt.milliseconds
        during()
        screen.settle()
        return felt.milliseconds != before
    }

    @Test
    fun answeringIsFeltAndHangingUpWhenAskedFor() {
        for ((answer, end) in listOf(true to false, false to true)) {
            prefs.setBoolean(PreferenceManager.KEY_VIBRATE_ON_ANSWER, answer)
            prefs.setBoolean(PreferenceManager.KEY_VIBRATE_ON_HANGUP, end)
            val call = phone.add(phone.call("0476000001", Call.STATE_DIALING))
            open()
            assertEquals("answered", answer, isFelt { phone.move(call, Call.STATE_ACTIVE) })
            assertEquals("over", end, isFelt { phone.end(call) })
        }
    }

    // Who it is

    private fun pictureTold() = journal.lines.last { "call screen: " in it && ", picture " in it }.substringAfter(", picture ")

    @Test
    fun theCallersPictureIsBehindTheCallOrElseTheOneOfAll() {
        val id = auk.save("Alice Durand", "0612345678")
        phone.talksTo("0612345678")
        open()
        screen.waitUntil("she is known") { screen.sees("Alice Durand") }
        assertEquals("none", pictureTold())
        runBlocking { assertTrue(CallBackgroundStore.saveDefault(app, picture(Color.BLUE))) }
        open()
        screen.waitUntil("the one of all") { pictureTold() == "the default one" }
        runBlocking { assertTrue(CallBackgroundStore.save(app, id, listOf("0612345678"), picture(Color.RED))) }
        open()
        screen.waitUntil("her own") { pictureTold() == "of its own" }
    }

    @Test
    fun aHiddenContactsPictureIsNotShown() {
        val id = auk.save(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), isPrivate = true))
        runBlocking { assertTrue(CallBackgroundStore.save(app, id, listOf("0612345678"), picture(Color.RED))) }
        for ((hidden, told) in listOf(false to "of its own", true to "none")) {
            auk.get<IContactsRepository>().setContactsHidden(listOf(id), hidden)
            val call = phone.rings("0612345678")
            open()
            screen.waitUntil("hidden $hidden, the picture is $told") { runCatching { pictureTold() }.getOrNull() == told }
            phone.end(call)
        }
    }

    @Test
    fun whoItIsStaysWhenTheContactsNoLongerAnswer() {
        auk.save(Contact(id = "", name = "Alice Durand", phoneNumbers = listOf("0612345678"), company = "Exemple SA"))
        phone.talksTo("0612345678")
        open()
        screen.waitUntil("she is known") { screen.sees("Alice Durand") && screen.tells("Exemple SA") }
        auk.contacts.broken = true
        prefs.setBoolean(PreferenceManager.KEY_AMOLED_MODE, true)
        screen.waitUntil("she is looked for again") { journal.lines.count { "call screen: " in it && ", picture " in it } >= 2 }
        screen.settle()
        assertTrue("${screen.texts()}", screen.sees("Alice Durand") && screen.tells("Exemple SA"))
    }

    @Test
    fun aNumberTaggedDuringTheCallIsToldWithTheNextSetting() {
        val tags = auk.get<NumberTagStore>()
        phone.talksTo("0476000001")
        open()
        assertFalse(screen.sees("Plombier"))
        tags.set("0476000001", "Plombier", null, null)
        prefs.setBoolean(PreferenceManager.KEY_AMOLED_MODE, true)
        screen.waitUntil("its tag") { screen.sees("Plombier") }
    }

    // The bars of the phone over it

    private fun hasDarkIcons() = screen.activity.window.insetsController!!.systemBarsAppearance and WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS != 0

    @Test
    fun thePhonesIconsAreReadableOverIt() {
        phone.talksTo("0476000001")
        open()
        assertTrue("dark ones on the light theme", hasDarkIcons())
    }

    @Test
    @Config(qualifiers = "fr-rFR-w411dp-h891dp-night-xhdpi")
    fun thePhonesIconsAreReadableOverItAtNight() {
        phone.talksTo("0476000001")
        open()
        assertFalse(hasDarkIcons())
    }

    // Its sound

    @Test
    fun theSoundGoesOnlyWhereThePhoneCanSendIt() {
        phone.talksTo("0476000001")
        phone.hear(CallAudioState.ROUTE_EARPIECE, supported = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH)
        open()
        screen.tap(R.string.audio_route_handset)
        for (route in listOf(R.string.audio_route_speaker, R.string.audio_route_bluetooth)) assertTrue(app.getString(route), screen.sees(route))
        assertFalse("nothing is plugged in", screen.sees(R.string.audio_route_headset))
    }
}

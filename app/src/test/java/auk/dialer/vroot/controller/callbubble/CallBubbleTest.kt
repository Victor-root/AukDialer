package auk.dialer.vroot.controller.callbubble

import android.app.KeyguardManager
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.ui.geometry.Offset
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeTelecom
import auk.dialer.vroot.testing.Finger
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class CallBubbleTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var phone: FakeTelecom
    private val whole: Rect get() = app.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        ShadowSettings.setCanDrawOverlays(true)
        prefs = auk.get()
        prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE, true)
        phone = auk.phone
    }

    /** What the app shows over the others, the bubble first. */
    private val windows: List<View> get() = screen.windows().filter { place(it).type == LayoutParams.TYPE_APPLICATION_OVERLAY }
    // What the phone was told of it last, which is where it shows.
    private fun place(window: View): LayoutParams = ReflectionHelpers.getField(window.parent, "mWindowAttributes")
    private val bubble get() = windows.first()
    private val isLeft get() = place(bubble).x < whole.centerX() / 2

    /** A call the user has left the screen of. */
    private fun talk(number: String = "0476000001"): Call = phone.talksTo(number).also { leaveTheCall() }
    private fun leaveTheCall() {
        CallService.isActivityVisible.value = true
        screen.settle()
        CallService.isActivityVisible.value = false
        screen.settle()
    }

    private val finger = Finger { bubble }
    private fun middle() = place(bubble).let { Offset(it.x + it.width / 2f, it.y + it.height / 2f) }
    private fun tapBubble() {
        finger.tap(middle())
        screen.settle()
    }
    private fun drag(by: Offset, steps: Int = 40, rest: Boolean = true) {
        val from = middle()
        finger.down(from)
        for (step in 1..steps) finger.move(from + by * (step / steps.toFloat()))
        if (rest) repeat(20) { finger.move(from + by) }
        finger.up(from + by)
        screen.settle()
    }

    // When it shows

    @Test
    fun itShowsOnceTheCallScreenIsLeftAndGoesWithTheCall() {
        val call = phone.talksTo("0476000001")
        CallService.isActivityVisible.value = true
        screen.settle()
        assertTrue(windows.isEmpty())
        CallService.isActivityVisible.value = false
        screen.settle()
        assertEquals(1, windows.size)
        assertTrue("${screen.texts()}", screen.sees(app.getString(R.string.call_bubble_description, "04 76 00 00 01")))
        CallService.isActivityVisible.value = true
        screen.settle()
        assertTrue("back on the call screen", windows.isEmpty())
        leaveTheCall()
        assertEquals(1, windows.size)
        phone.end(call)
        screen.settle()
        assertTrue(windows.isEmpty())
    }

    @Test
    fun itStaysAwayWhenOffOrNotAllowed() {
        ShadowSettings.setCanDrawOverlays(false)
        talk()
        assertTrue(windows.isEmpty())
        ShadowSettings.setCanDrawOverlays(true)
        prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE, false)
        leaveTheCall()
        assertTrue(windows.isEmpty())
        prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE, true)
        screen.settle()
        assertEquals("switched on during the call", 1, windows.size)
    }

    @Test
    fun aRingingCallIsNotForTheBubble() {
        phone.rings("0476000001")
        leaveTheCall()
        assertTrue(windows.isEmpty())
    }

    @Test
    fun itLeavesTheAppBelowItsKeyboardAndItsTouches() {
        talk()
        assertTrue(place(bubble).flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue("no larger than itself", place(bubble).width < whole.width() / 3 && place(bubble).height < whole.height() / 6)
    }

    // What it says

    // By the real time, of which a slow machine takes more.
    private val justBegun = Regex("0?0:\\d\\d")

    @Test
    fun itNamesTheCallerAndHowLongTheCallLasts() {
        auk.save("Alice Durand", "0612345678")
        phone.talksTo("0612345678")
        leaveTheCall()
        screen.waitUntil("her name") { screen.sees(app.getString(R.string.call_bubble_description, "Alice Durand")) }
        assertTrue("${screen.texts()}", screen.texts().any(justBegun::matches))
        tapBubble()
        assertTrue("${screen.texts()}", screen.sees("Alice Durand") && screen.sees("06 12 34 56 78"))
    }

    // Where it is

    @Test
    fun itStartsOnTheRightAndComesBackWhereItWasLeft() {
        val call = talk()
        assertFalse(isLeft)
        val height = place(bubble).y
        assertTrue("in the upper part", height in whole.height() / 8..whole.height() / 2)
        drag(Offset(-600f, 700f))
        assertTrue(isLeft)
        assertEquals("on the side's edge", 0, place(bubble).x)
        val left = place(bubble).y
        assertEquals(height + 700f, left.toFloat(), 40f)
        phone.end(call)
        screen.settle()
        talk()
        assertEquals(0, place(bubble).x)
        assertEquals("kept to the thousandth of the screen", left.toFloat(), place(bubble).y.toFloat(), 2f)
    }

    @Test
    fun letGoHalfwayItGoesToTheNearestSide() {
        talk()
        val edge = place(bubble).x
        drag(Offset(-250f, 0f))
        assertEquals("back to the right", edge, place(bubble).x)
        drag(Offset(-450f, 0f))
        assertEquals(0, place(bubble).x)
        drag(Offset(200f, 0f))
        assertEquals(0, place(bubble).x)
    }

    @Test
    fun thrownItGoesToTheSideItIsHeadedFor() {
        talk()
        drag(Offset(-200f, 0f), steps = 4, rest = false)
        assertTrue(isLeft)
    }

    @Test
    fun itNeverLeavesTheScreen() {
        talk()
        drag(Offset(300f, -3000f))
        assertTrue(place(bubble).y >= 0 && place(bubble).x + place(bubble).width <= whole.width())
        drag(Offset(300f, 5000f))
        assertTrue(place(bubble).y + place(bubble).height <= whole.height())
    }

    @Test
    @Config(sdk = [29])
    @Suppress("DEPRECATION")
    fun onAndroid10ItKeepsClearOfTheBarsToo() {
        val display = app.getSystemService(WindowManager::class.java).defaultDisplay
        val all = Point().also(display::getRealSize)
        // The navigation bar takes the bottom, which older versions tell by what they leave to the apps.
        shadowOf(display).setHeight(all.y - 96)
        talk()
        assertEquals(1, windows.size)
        assertEquals("on the right", all.x, place(bubble).x + place(bubble).width)
        drag(Offset(300f, 5000f))
        assertTrue("${place(bubble).y}", place(bubble).y + place(bubble).height <= all.y - 96)
        drag(Offset(300f, -5000f))
        val statusBar = app.resources.run { getDimensionPixelSize(getIdentifier("status_bar_height", "dimen", "android")) }
        assertTrue("$statusBar", statusBar > 0 && place(bubble).y >= statusBar)
        tapBubble()
        assertTrue(screen.sees(R.string.action_end_call))
    }

    /** The phone turned, or turned back. */
    private fun turn(shape: String) {
        RuntimeEnvironment.setQualifiers("+$shape")
        val context = generateSequence(bubble.context) { (it as? ContextWrapper)?.baseContext }.first { it.javaClass.simpleName == "WindowContext" }
        ReflectionHelpers.callInstanceMethod<Unit>(context, "dispatchConfigurationChanged", ClassParameter.from(Configuration::class.java, app.resources.configuration))
        screen.settle()
    }

    @Test
    fun onAPhoneThatIsTurnedItKeepsItsSideAndItsShareOfTheWay() {
        talk()
        drag(Offset(0f, 500f))
        fun share() = place(bubble).run { y.toFloat() / (whole.height() - height) }
        val before = share()
        tapBubble()
        assertEquals(2, windows.size)
        turn("w891dp-h411dp-land")
        assertEquals("its controls were for the other shape", 1, windows.size)
        assertEquals(whole.width(), place(bubble).x + place(bubble).width)
        assertEquals(before, share(), 0.02f)
        turn("w411dp-h891dp-port")
        assertEquals(whole.width(), place(bubble).x + place(bubble).width)
        assertEquals(before, share(), 0.02f)
    }

    @Test
    fun itTellsWhatTheCallIsDoing() {
        val call = talk()
        assertTrue("${screen.states()}", justBegun.matches(screen.states().single()))
        phone.move(call, Call.STATE_HOLDING)
        screen.settle()
        assertEquals(listOf(app.getString(R.string.call_status_on_hold)), screen.states())
    }

    // Its controls

    @Test
    fun aTapOpensItsControlsAndAnotherClosesThem() {
        talk()
        tapBubble()
        assertEquals(2, windows.size)
        assertTrue(screen.sees(R.string.action_end_call) && screen.sees(R.string.action_mute))
        tapBubble()
        assertEquals(1, windows.size)
        tapBubble()
        assertEquals(2, windows.size)
        drag(Offset(-100f, 0f))
        assertEquals("moved, it closes them", 1, windows.size)
    }

    @Test
    fun itsControlsDoWhatTheySay() {
        talk()
        phone.hear(CallAudioState.ROUTE_EARPIECE)
        tapBubble()
        phone.asked.clear()
        screen.tap(R.string.action_mute)
        assertEquals(listOf("mute true"), phone.asked)
        phone.hear(CallAudioState.ROUTE_EARPIECE, muted = true)
        screen.settle()
        assertTrue(screen.sees(R.string.action_unmute))
        phone.asked.clear()
        screen.tap(R.string.audio_route_speaker)
        assertTrue("${phone.asked}", phone.asked.single().startsWith("setAudioRoute ${CallAudioState.ROUTE_SPEAKER}"))
        phone.asked.clear()
        screen.tap(R.string.action_end_call)
        assertTrue("${phone.asked}", phone.asked.single().startsWith("disconnectCall"))
    }

    @Test
    fun itLeadsBackToTheCallScreen() {
        talk()
        tapBubble()
        screen.sent()
        screen.tap(R.string.ongoing_call_return)
        val back = screen.sent().single()
        assertEquals(auk.get<LauncherIconManager>().callScreenComponent(), back.component)
        assertTrue(back.flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT != 0)
        assertEquals("the controls close", 1, windows.size)
    }

    @Test
    fun aTouchElsewhereClosesTheControls() {
        talk()
        tapBubble()
        val controls = windows.last()
        Finger { controls }.outside(middle())
        screen.settle()
        assertEquals("that one is for the bubble", 2, windows.size)
        Finger { controls }.outside(Offset(100f, 1500f))
        screen.settle()
        assertEquals(1, windows.size)
    }

    @Test
    fun theControlsOpenBesideTheBubble() {
        talk()
        tapBubble()
        val controls = place(windows.last())
        assertEquals("clear of it", place(bubble).let { whole.width() - it.x }, controls.x)
        assertTrue(controls.x + controls.width <= whole.width())
    }

    // Ringing over an app that fills the screen

    /** Rings as over a game or a film, which the bench has none of. */
    private fun ringInTheBubble(number: String? = "0476000001"): Call {
        val call = phone.rings(number)
        fun told(name: String) = ReflectionHelpers.getStaticField<MutableStateFlow<Any?>>(CallService::class.java, name)
        told("_ringingInBubble").value = call
        told("_callScreenLeft").value = true
        screen.settle()
        return call
    }

    @Test
    fun aCallThatRingsInItBringsItsControls() {
        auk.get<NumberTagStore>().set("0476000001", "Plombier", null, null)
        ringInTheBubble()
        assertEquals(2, windows.size)
        assertTrue("${screen.texts()}", screen.sees(R.string.action_decline) && screen.sees(R.string.action_answer) && screen.sees(R.string.action_message))
        screen.waitUntil("who it may be") { screen.tells("Plombier") }
        Finger { windows.last() }.outside(Offset(100f, 1500f))
        screen.settle()
        assertEquals("a game is touched all the time", 2, windows.size)
    }

    @Test
    fun onAPhoneThatIsTurnedItsControlsComeAgain() {
        ringInTheBubble()
        turn("w891dp-h411dp-land")
        assertEquals(2, windows.size)
        assertTrue(screen.sees(R.string.action_answer))
    }

    @Test
    fun itIsAnsweredOrDeclinedThere() {
        val call = ringInTheBubble()
        phone.asked.clear()
        screen.tap(R.string.action_answer)
        assertTrue("${phone.asked}", phone.asked.single().startsWith("answerCall"))
        phone.move(call, Call.STATE_ACTIVE)
        screen.settle()
        assertEquals("the controls close, the bubble stays", 1, windows.size)
        phone.end(call)
        screen.settle()
        ringInTheBubble()
        phone.asked.clear()
        screen.tap(R.string.action_decline)
        assertTrue("${phone.asked}", phone.asked.single().startsWith("rejectCall"))
        assertEquals(1, windows.size)
    }

    @Test
    fun controlsThatCameByThemselvesIgnoreAFingerAlreadyThere() {
        val touched = SystemClock.uptimeMillis()
        ringInTheBubble()
        val controls = windows.last()
        val early = MotionEvent.obtain(touched, SystemClock.uptimeMillis(), MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        assertTrue("kept from its buttons", controls.dispatchTouchEvent(early))
    }

    // Android 10 lays a window out to learn that an app fills the screen, as one always does on the bench.
    @Test
    @Config(sdk = [29])
    fun overAGameItRingsThereUntilThePhoneIsLocked() {
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(true)
        while (shadowApp.nextStartedActivity != null) Unit
        val call = phone.rings("0476000001")
        screen.settle()
        assertEquals("the bubble and its controls", 2, windows.size)
        assertTrue("${screen.texts()}", screen.sees(R.string.action_answer))
        assertEquals("the game is not left", null, shadowApp.nextStartedActivity)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        screen.settle()
        assertEquals("woken up without a lock", call, CallService.ringingInBubble.value)

        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        screen.settle()
        assertTrue("${shadowApp.peekNextStartedActivity()}", shadowApp.nextStartedActivity.component!!.className.contains("CallAlias"))
        assertEquals("the bubble gives way", emptyList<View>(), windows)
    }

    @Test
    @Config(sdk = [29])
    fun itRingsThereOnlyWhenOnAndThePhoneInUse() {
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        fun ringsThere(): Boolean {
            val call = phone.rings("0476000001")
            screen.settle()
            return (CallService.ringingInBubble.value == call).also {
                phone.end(call)
                phone.remove(call)
                screen.settle()
            }
        }
        power.turnScreenOn(true)
        assertTrue(ringsThere())
        prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE, false)
        assertFalse("off", ringsThere())
        prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE, true)
        power.turnScreenOn(false)
        assertFalse("asleep", ringsThere())
        power.turnScreenOn(true)
        keyguard.setKeyguardLocked(true)
        assertFalse("locked", ringsThere())
        keyguard.setKeyguardLocked(false)
        val talk = phone.talksTo("0476000002")
        CallService.isActivityVisible.value = true
        screen.settle()
        assertFalse("the call screen is there already", ringsThere())
        phone.end(talk)
    }

    @Test
    fun aHiddenCallerCannotBeWrittenTo() {
        ringInTheBubble(number = null)
        assertTrue(screen.sees(R.string.action_answer))
        assertFalse(screen.sees(R.string.action_message))
    }
}

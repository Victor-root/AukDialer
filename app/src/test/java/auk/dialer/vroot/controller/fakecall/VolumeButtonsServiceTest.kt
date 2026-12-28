package auk.dialer.vroot.controller.fakecall

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.setDefaultDialer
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioManager
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** The volume as the phone's own buttons change it. */
@Implements(AudioManager::class)
class FakeVolume : ShadowAudioManager() {
    @Implementation
    fun adjustSuggestedStreamVolume(direction: Int, suggestedStreamType: Int, flags: Int) {
        changes += direction
    }

    companion object {
        val changes = mutableListOf<Int>()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [FakeVolume::class])
class VolumeButtonsServiceTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var prefs: PreferenceManager
    private val audio = app.getSystemService(AudioManager::class.java)
    private val power = shadowOf(app.getSystemService(PowerManager::class.java))
    private val display = shadowOf(app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
    private val fakeCalls get() = auk.get<FakeCalls>()
    private val controller = lazy {
        Robolectric.buildService(VolumeButtonsService::class.java).create().also {
            ReflectionHelpers.callInstanceMethod<Unit>(it.get(), "onServiceConnected")
        }
    }
    private val service get() = controller.value.get()

    @Before
    fun setUp() {
        prefs = auk.get()
        setDefaultDialer()
        power.setIgnoringBatteryOptimizations(app.packageName, true)
        power.turnScreenOn(true)
        FakeVolume.changes.clear()
        ReflectionHelpers.setStaticField(VolumeButtonsService::class.java, "bothHeldAt", null)
        // The buttons are seen to be held or pressed by how long after the last one they come.
        pass(100_000)
    }

    private fun choose(gesture: VolumeGesture) {
        prefs.setInt(PreferenceManager.KEY_FAKE_CALL_GESTURE, gesture.value)
        service
        pass()
    }

    private fun pass(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun key(code: Int, down: Boolean) =
        ReflectionHelpers.callInstanceMethod<Boolean>(service, "onKeyEvent", ReflectionHelpers.ClassParameter.from(KeyEvent::class.java, KeyEvent(if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code)))

    private fun up(down: Boolean) = key(KeyEvent.KEYCODE_VOLUME_UP, down)
    private fun down(down: Boolean) = key(KeyEvent.KEYCODE_VOLUME_DOWN, down)

    @Test
    fun theGestureChosenAsksForTheFakeCall() {
        choose(VolumeGesture.UpTwice)
        repeat(2) { assertFalse("the volume changes too", up(true)); pass(50); assertFalse(up(false)); pass(50) }
        assertNull(fakeCalls.scheduledAt)
        pass(500)
        assertNotNull(fakeCalls.scheduledAt)
        assertFalse(VolumeButtonsService.hasJustSeenBothHeld())
    }

    @Test
    fun anotherGestureTakesOverAsSoonAsItIsChosen() {
        choose(VolumeGesture.UpTwice)
        choose(VolumeGesture.DownHeld)
        assertTrue("kept from Android until it is known to be held", down(true))
        pass(900)
        assertNotNull(fakeCalls.scheduledAt)
    }

    @Test
    fun bothHeldIsRememberedForAndroidsOwnShortcut() {
        choose(VolumeGesture.BothHeld)
        assertTrue(up(true))
        assertTrue(down(true))
        pass(900)
        assertTrue(up(false))
        assertNotNull(fakeCalls.scheduledAt)
        assertTrue(VolumeButtonsService.hasJustSeenBothHeld())
        fakeCalls.cancel()
        Robolectric.buildActivity(FakeCallTriggerActivity::class.java, Intent()).create()
        assertNull("Android's shortcut does not ask a second time", fakeCalls.scheduledAt)
        pass(6000)
        assertFalse(VolumeButtonsService.hasJustSeenBothHeld())
        Robolectric.buildActivity(FakeCallTriggerActivity::class.java, Intent()).create()
        assertNotNull(fakeCalls.scheduledAt)
    }

    @Test
    fun aShortPressStillChangesTheVolume() {
        choose(VolumeGesture.UpHeld)
        assertTrue(up(true))
        pass(100)
        up(false)
        assertEquals(listOf(AudioManager.ADJUST_RAISE), FakeVolume.changes)
        assertNull(fakeCalls.scheduledAt)
        choose(VolumeGesture.DownHeld)
        down(true)
        pass(100)
        down(false)
        assertEquals(listOf(AudioManager.ADJUST_RAISE, AudioManager.ADJUST_LOWER), FakeVolume.changes)
    }

    @Test
    fun withoutAGestureTheButtonsAreAndroids() {
        choose(VolumeGesture.None)
        assertFalse(up(true))
        assertFalse(key(KeyEvent.KEYCODE_HEADSETHOOK, true))
        pass(2000)
        assertNull(fakeCalls.scheduledAt)
    }

    @Test
    fun duringACallTheButtonsAreForTheCall() {
        choose(VolumeGesture.UpHeld)
        auk.phone.rings("111")
        assertFalse(up(true))
        pass(900)
        assertNull(fakeCalls.scheduledAt)
    }

    @Test
    fun aReleaseThatWasLostDoesNotLeaveTheButtonDown() {
        choose(VolumeGesture.BothHeld)
        up(true)
        pass(300)
        // The screen went off here: nobody told it was let go.
        pass(10_000)
        down(true)
        pass(900)
        assertNull("one button only", fakeCalls.scheduledAt)
    }

    private fun playMusic(playing: Boolean) {
        shadowOf(audio).setIsMusicActive(playing)
        val music = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        shadowOf(audio).setActivePlaybackConfigurationsFor(if (playing) listOf(music) else emptyList(), true)
        pass()
    }

    @Test
    fun whileMusicPlaysASingleButtonOnlyChangesTheVolume() {
        choose(VolumeGesture.UpHeld)
        playMusic(true)
        assertFalse(up(true))
        pass(900)
        assertNull(fakeCalls.scheduledAt)
        up(false)
        playMusic(false)
        up(true)
        pass(900)
        assertNotNull(fakeCalls.scheduledAt)
    }

    // With the screen off

    private val session: MediaSession?
        get() = ReflectionHelpers.getField<ScreenOffVolumeButtons?>(service, "screenOff")?.let { ReflectionHelpers.getField(it, "session") }

    private fun sleep() {
        power.turnScreenOn(false)
        display.setState(Display.STATE_OFF)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        pass()
    }

    /** What Android tells a player of the volume buttons: 1 up, -1 down, 0 let go. */
    private fun hears(direction: Int) = ReflectionHelpers.getField<VolumeProvider>(session, "mVolumeProvider").onAdjustVolume(direction)

    @Test
    fun withTheScreenOffTheGestureStillWorks() {
        choose(VolumeGesture.DownTwice)
        assertNull(session)
        sleep()
        assertTrue(session!!.isActive)
        repeat(2) { hears(-1); pass(50); hears(0); pass(50) }
        pass(500)
        assertNotNull(fakeCalls.scheduledAt)
        power.turnScreenOn(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        pass()
        assertNull("the buttons go back to Android", session)
    }

    @Test
    fun aPressGivenBackWithTheScreenOffChangesNothing() {
        choose(VolumeGesture.UpHeld)
        sleep()
        hears(1)
        pass(100)
        hears(0)
        assertTrue(FakeVolume.changes.isEmpty())
        assertNull(fakeCalls.scheduledAt)
    }

    @Test
    fun onAnAlwaysOnDisplayTheButtonIsNotCountedTwice() {
        choose(VolumeGesture.UpHeld)
        sleep()
        display.setState(Display.STATE_DOZE)
        hears(1)
        pass(900)
        assertNull(fakeCalls.scheduledAt)
    }

    @Test
    fun withTheScreenOffTheButtonsAreLeftToTheMusic() {
        choose(VolumeGesture.UpHeld)
        sleep()
        assertNotNull(session)
        playMusic(true)
        assertNull(session)
        playMusic(false)
        assertNotNull(session)
    }

    @Test
    fun aServiceStartedWithTheScreenOffListensAtOnce() {
        power.turnScreenOn(false)
        choose(VolumeGesture.UpHeld)
        assertNotNull(session)
    }

    @Test
    fun duringACallTheButtonsAreNotListenedToWithTheScreenOff() {
        choose(VolumeGesture.DownTwice)
        audio.mode = AudioManager.MODE_IN_CALL
        sleep()
        assertNull(session)
        audio.mode = AudioManager.MODE_NORMAL
        pass()
        assertNotNull("the call is over", session)
        choose(VolumeGesture.None)
        assertNull(session)
    }

    @Test
    fun turnedOffTheServiceLetsGoOfEverything() {
        choose(VolumeGesture.UpHeld)
        sleep()
        val before = shadowOf(app).registeredReceivers.size
        val inUse = session
        controller.value.destroy()
        assertNotNull(inUse)
        assertNull(session)
        assertTrue(shadowOf(app).registeredReceivers.size < before)
    }

    @Test
    fun itIsKnownWhetherTheServiceIsOn() {
        assertFalse(VolumeButtonsService.isOn(app))
        val accessibility = shadowOf(app.getSystemService(AccessibilityManager::class.java))
        fun service(name: String) = AccessibilityServiceInfo().also {
            ReflectionHelpers.setField(it, "mResolveInfo", ResolveInfo().apply { serviceInfo = ServiceInfo().apply { packageName = app.packageName; this.name = name } })
            ReflectionHelpers.setField(it, "mComponentName", ComponentName(app.packageName, name))
        }
        accessibility.setEnabledAccessibilityServiceList(listOf(service("org.example.Reader")))
        assertFalse(VolumeButtonsService.isOn(app))
        accessibility.setEnabledAccessibilityServiceList(listOf(service("org.example.Reader"), service(VolumeButtonsService::class.java.name)))
        assertTrue(VolumeButtonsService.isOn(app))
    }
}

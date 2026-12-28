package auk.dialer.vroot.controller.journal

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.graphics.Color
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.JournalRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ServiceStateBuilder
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class PhoneWatchTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val journal = JournalRule()

    private inline fun <reified T : Any> service(): T = app.getSystemService(T::class.java)

    /** What was noted since the last time. */
    private var read = 0
    private fun news(): List<String> = journal.lines.let { all -> all.drop(read).also { read = all.size } }

    private fun broadcast(action: String, extras: Intent.() -> Unit = {}) = app.sendBroadcast(Intent(action).apply(extras))

    @Test
    fun itTellsHowThePhoneStandsAndOnlyWhenThatChanges() {
        assertTrue("phone: screen on, awake, unlocked, app importance foreground, audio mode normal" in news())
        PhoneWatch.noteState()
        assertEquals(emptyList<String>(), news())
        shadowOf(service<KeyguardManager>()).setKeyguardLocked(true)
        shadowOf(service<PowerManager>()).turnScreenOn(false)
        service<AudioManager>().mode = AudioManager.MODE_IN_CALL
        PhoneWatch.noteState()
        assertEquals(listOf("audio: mode now in call"), news().filter { "audio: " in it })
        assertEquals(1, journal.lines.count { it.endsWith("asleep, locked, app importance foreground, audio mode in call") })
    }

    @Test
    fun whatThePhoneAnnouncesIsNoted() {
        news()
        broadcast(Intent.ACTION_SCREEN_OFF)
        broadcast(Intent.ACTION_USER_PRESENT)
        broadcast(Intent.ACTION_AIRPLANE_MODE_CHANGED) { putExtra("state", true) }
        broadcast(Intent.ACTION_HEADSET_PLUG) { putExtra("state", 1).putExtra("name", "Alice's headset") }
        broadcast(Intent.ACTION_HEADSET_PLUG) { putExtra("state", 0) }
        broadcast("android.media.VOLUME_CHANGED_ACTION") {
            putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", AudioManager.STREAM_RING).putExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", 4)
        }
        broadcast(Intent.ACTION_POWER_CONNECTED)
        assertEquals(
            listOf(
                "phone: screen off", "phone: unlocked by the user", "phone: airplane mode on", "phone: wired headset plugged in",
                "phone: wired headset unplugged", "phone: volume of ringing now 4", "phone: action power connected"
            ),
            news()
        )
    }

    @Test
    fun whatIsAskedOfThePhoneIsAnsweredAsItStands() {
        news()
        shadowOf(service<PowerManager>()).setIsPowerSaveMode(true)
        shadowOf(service<PowerManager>()).setIsDeviceIdleMode(true)
        service<AudioManager>().ringerMode = AudioManager.RINGER_MODE_VIBRATE
        shadowOf(service<NotificationManager>()).setNotificationPolicyAccessGranted(true)
        service<NotificationManager>().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        broadcast(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        broadcast(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
        broadcast(AudioManager.RINGER_MODE_CHANGED_ACTION)
        broadcast(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        val told = news()
        for (line in listOf(
            "phone: battery saver on", "phone: deep sleep (Doze) on", "phone: ringer now vibrate", "phone: Do Not Disturb now on, nothing gets through"
        )) assertTrue("$line is not in $told", line in told)
    }

    @Test
    fun aScreenIsFollowedFromItsStartToItsEndWithoutWhatOpenedIt() {
        news()
        val screen = Robolectric.buildActivity(Activity::class.java, Intent(Intent.ACTION_DIAL, Uri.parse("tel:0612345678")))
        screen.setup()
        assertEquals(listOf("Activity: created for DIAL", "Activity: started", "Activity: resumed"), news().filter { it.startsWith("Activity") })
        screen.recreate()
        news().let {
            assertTrue("$it", "Activity: destroyed to be rebuilt" in it)
            assertTrue("$it", "Activity: created for DIAL, rebuilt" in it)
        }
        screen.pause().stop()
        screen.get().finish()
        screen.destroy()
        assertEquals(listOf("Activity: paused", "Activity: stopped", "Activity: destroyed, finished"), news().filter { it.startsWith("Activity") })
        Robolectric.buildActivity(Activity::class.java).setup().pause().stop().destroy()
        news().let {
            assertTrue("$it", "Activity: created for no action" in it)
            assertTrue("$it", "Activity: destroyed by the phone" in it)
        }
    }

    @Test
    fun whatWasAllowedOrRefusedMeanwhileIsToldOnTheWayBack() {
        val screen = Robolectric.buildActivity(Activity::class.java).setup()
        assertFalse(news().any { "from now on" in it })
        grant(Manifest.permission.READ_CONTACTS)
        screen.pause().resume()
        assertEquals(listOf("phone: READ_CONTACTS allowed from now on"), news().filter { "from now on" in it })
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        shadowOf(service<NotificationManager>()).setNotificationsEnabled(false)
        screen.pause().resume()
        assertEquals(
            setOf("phone: READ_CONTACTS REFUSED from now on", "phone: notifications REFUSED from now on"),
            news().filter { "from now on" in it }.toSet()
        )
        screen.pause().resume()
        assertFalse(news().any { "from now on" in it })
    }

    @Test
    fun aSettingIsToldAsItChanges() {
        news()
        val prefs = auk.get<PreferenceManager>()
        prefs.setBoolean(PreferenceManager.KEY_AMOLED_MODE, true)
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NAME, "Alice")
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NAME, null)
        assertEquals(listOf("setting: amoled_mode=true", "setting: fake_call_name=set", "setting: fake_call_name=removed"), news())
    }

    @Test
    fun aDeviceToHearCallsOnIsToldByItsKind() {
        news()
        val headset = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO).build()
        shadowOf(service<AudioManager>()).addOutputDevice(headset, true)
        assertEquals(listOf("audio: Bluetooth calls available"), news())
        shadowOf(service<AudioManager>()).removeOutputDevice(headset, true)
        assertEquals(listOf("audio: Bluetooth calls gone"), news())
        shadowOf(service<AudioManager>()).callOnCommunicationDeviceChangedListeners(headset)
        assertEquals(listOf("audio: voice now through Bluetooth calls"), news())
        shadowOf(service<AudioManager>()).callOnCommunicationDeviceChangedListeners(null)
        assertEquals(listOf("audio: voice now through nothing"), news())
    }

    @Test
    fun theNetworkAndTheSimsAreToldByTheirStateAndTheirCount() {
        news()
        fun network(state: Int) = shadowOf(service<TelephonyManager>()).setServiceState(
            ServiceStateBuilder.newBuilder().setVoiceRegState(state).setOperatorName("Example Mobile", "Example", "99999").build()
        )
        network(ServiceState.STATE_OUT_OF_SERVICE)
        assertEquals(listOf("phone: mobile network without service"), news())
        network(ServiceState.STATE_OUT_OF_SERVICE)
        assertEquals("the same is not told again", emptyList<String>(), news())
        network(ServiceState.STATE_IN_SERVICE)
        assertEquals(listOf("phone: mobile network in service"), news())

        shadowOf(service<SubscriptionManager>()).setReadPhoneStatePermission(true)
        setSubscriptions(subscription(1, 0, "Alice perso", Color.RED), subscription(2, 1, "Alice pro", Color.BLUE))
        assertEquals(listOf("phone: 2 SIMs in use"), news())
        setSubscriptions(subscription(1, 0, "Alice", Color.RED), subscription(2, 1, "Alice pro", Color.BLUE))
        assertEquals(emptyList<String>(), news())
        shadowOf(service<SubscriptionManager>()).setReadPhoneStatePermission(false)
        setSubscriptions()
        assertEquals("a phone that refuses is left alone", emptyList<String>(), news())
    }

    @Test
    fun theDisplayIsToldWhenItChangesTheScreens() {
        fun turnInto(qualifiers: String) {
            RuntimeEnvironment.setQualifiers(qualifiers)
            app.onConfigurationChanged(app.resources.configuration)
        }
        turnInto("+fr-rFR-w400dp-h800dp-port")
        news()
        turnInto("+land-night")
        val told = news().filter { "display settings" in it }
        assertEquals("$told", 1, told.size)
        assertTrue("$told", told.single().startsWith("phone: display settings now 800x400 dp, landscape, density "))
        assertTrue("$told", told.single().endsWith(", dark, language fr-FR"))
        app.onConfigurationChanged(app.resources.configuration)
        assertFalse(news().any { "display settings" in it })
        @Suppress("DEPRECATION")
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertEquals(listOf("phone: asks the app to free memory, level 80"), news())
    }

    // During a call

    @Test
    fun anAppThePhoneHeldBackDuringACallSaysForHowLong() {
        news()
        PhoneWatch.follow("calls", true)
        journal.watch.idleFor(Duration.ofSeconds(3))
        assertFalse("${journal.lines}", journal.lines.any { "not left to run" in it })
        ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(4))
        journal.watch.idleFor(Duration.ofMillis(500))
        val held = news().filter { "not left to run" in it }
        assertEquals(listOf("phone: the app was not left to run for 4.50 s, of which the phone slept 4.00 s"), held)
    }

    @Test
    fun duringACallTheStateIsLookedAtUntilTheLastReasonIsGone() {
        news()
        PhoneWatch.follow("calls", true)
        PhoneWatch.follow("fake call", true)
        journal.watch.idle()
        fun lock(locked: Boolean) = shadowOf(service<KeyguardManager>()).setKeyguardLocked(locked)
        lock(true)
        journal.watch.idleFor(Duration.ofMillis(500))
        assertTrue(news().single().contains(" locked,"))
        PhoneWatch.follow("calls", false)
        journal.watch.idle()
        lock(false)
        journal.watch.idleFor(Duration.ofMillis(500))
        assertTrue("one reason still stands", news().single().contains(" unlocked,"))
        PhoneWatch.follow("fake call", false)
        journal.watch.idle()
        lock(true)
        journal.watch.idleFor(Duration.ofSeconds(5))
        assertEquals(emptyList<String>(), news())
    }
}

/** What the phone says of the app's earlier lives, told as it starts. */
@RunWith(RobolectricTestRunner::class)
class EarlierEndsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val before = object : ExternalResource() {
        override fun before() {
            end(ApplicationExitInfo.REASON_LOW_MEMORY, 1_700_000_000_000, "auk.dialer.vroot", RunningAppProcessInfo.IMPORTANCE_CACHED)
            end(
                ApplicationExitInfo.REASON_ANR, 1_700_000_100_000, "auk.dialer.vroot:fakecall", RunningAppProcessInfo.IMPORTANCE_FOREGROUND,
                "user request after error: Input dispatching timed out for Alice", """
                |"Signal Catcher" daemon
                |  at not.this.one(No.java:1)
                |
                |"main" prio=5 tid=1 Blocked
                |  | group="main"
                |  at auk.dialer.vroot.Some.where(Some.kt:12)
                |  - waiting to lock
                |  at android.os.Looper.loop(Looper.java:294)
                |
                |"other" prio=5
                |  at not.this.one.either(No.java:2)
                """.trimMargin()
            )
        }
    }
    @get:Rule(order = 2) val journal = JournalRule()

    private fun end(reason: Int, at: Long, process: String, importance: Int, description: String? = null, trace: String? = null) =
        shadowOf(app.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
            ApplicationExitInfoBuilder.newBuilder().setReason(reason).setTimestamp(at).setProcessName(process).setImportance(importance)
                .setDescription(description).setTraceInputStream(trace?.byteInputStream()).build()
        )

    @Test
    fun theyAreToldOnceTheOldestFirst() {
        val told = journal.lines.filter { it.startsWith("earlier: ") }
        assertEquals("$told", 3, told.size)
        assertTrue(told[0], told[0].startsWith("earlier: the process of the app ended on 14 November "))
        assertTrue(told[0], ": the phone was short of memory, importance cached (may be frozen), " in told[0])
        assertTrue(told[1], told[1].startsWith("earlier: the process fakecall ended on "))
        assertTrue(told[1], ": it did not answer (ANR), importance foreground, user request after error: … dispatching timed out for …" in told[1])
        assertEquals("earlier: it was stuck at auk.dialer.vroot.Some.where(Some.kt:12) < android.os.Looper.loop(Looper.java:294)", told[2])

        end(ApplicationExitInfo.REASON_CRASH, 1_700_000_200_000, "auk.dialer.vroot", RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
        ReflectionHelpers.callInstanceMethod<Unit>(PhoneWatch, "noteEarlierEnds")
        val since = journal.lines.filter { it.startsWith("earlier: ") }.drop(3)
        assertEquals("$since", 1, since.size)
        assertTrue("$since", ": it crashed, importance foreground" in since.single())
    }
}

/** On Android 10, which tells neither of these. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class PhoneWatchOnAndroid10Test {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val journal = JournalRule()

    @Test
    fun itIsKeptAllTheSame() {
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        val lines = journal.lines
        assertTrue("$lines", "phone: screen off" in lines)
        assertTrue("$lines", lines.any { it.startsWith("phone: screen on, awake, unlocked, ") })
        assertFalse("$lines", lines.any { "FAILED" in it })
    }
}

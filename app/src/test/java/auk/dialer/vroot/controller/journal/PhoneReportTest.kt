package auk.dialer.vroot.controller.journal

import android.Manifest
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.CallLog.Calls
import android.telecom.Call
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.SensorBuilder
import org.robolectric.shadows.ServiceStateBuilder
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
class PhoneReportTest {
    @get:Rule val auk = AppRule()

    private inline fun <reified T : Any> service(): T = app.getSystemService(T::class.java)

    /** What the report says of [part]. */
    private fun told(part: String): String =
        PhoneReport.build(app).lines().single { it.startsWith("$part: ") }.removePrefix("$part: ")

    @Test
    fun everyPartIsThere() {
        val parts = PhoneReport.build(app).lines().filter(String::isNotEmpty).map { it.substringBefore(": ") }
        assertEquals(
            listOf(
                "copied", "app", "phone", "display", "allowed", "permissions", "battery", "sound", "vibration", "sensors", "sims", "calls",
                "blocked lately", "recording", "settings changed from the start"
            ), parts
        )
        assertTrue(told("app"), told("app").startsWith("${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), installed "))
        assertEquals("none", told("calls"))
    }

    @Test
    fun whyCallsWereBlockedIsToldTheLastFirstWithoutWhose() {
        assertEquals("none", told("blocked lately"))
        val at = 1_798_000_000_000
        fun blocked(number: String, date: Long, reason: Int, filter: String? = null) =
            logCall(number, date, Calls.BLOCKED_TYPE) { put(Calls.BLOCK_REASON, reason); put(Calls.CALL_SCREENING_APP_NAME, filter) }
        logCall("0699999999", at + 9_000, Calls.MISSED_TYPE)
        blocked("0612345678", at, Calls.BLOCK_REASON_DIRECT_TO_VOICEMAIL)
        blocked("0711111111", at + 1_000, Calls.BLOCK_REASON_CALL_SCREENING_SERVICE, "Filter")
        val told = told("blocked lately")
        assertEquals("${moment(at + 1_000)} a call filter app (Filter); ${moment(at)} the contact is set to go to voicemail", told)
        repeat(6) { blocked("0612345678", at + 2_000 + it, Calls.BLOCK_REASON_BLOCKED_NUMBER) }
        assertEquals(5, told("blocked lately").split("; ").size)
    }

    @Test
    fun whatTheAppMayDoIsToldOneByOne() {
        val before = told("allowed")
        for (no in listOf("default phone app", "over other apps", "unrestricted in the background", "volume buttons service", "lock code")) {
            assertTrue("$no: $before", "$no NO" in before)
        }
        setDefaultDialer()
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(service<PowerManager>()).setIgnoringBatteryOptimizations(app.packageName, true)
        shadowOf(service<KeyguardManager>()).setIsDeviceSecure(true)
        val after = told("allowed")
        for (yes in listOf("default phone app", "over other apps", "unrestricted in the background", "lock code", "notifications", "unlocked since it started")) {
            assertTrue("$yes: $after", "$yes yes" in after)
        }
        assertTrue(after, "volume buttons service NO" in after)
    }

    @Test
    fun aKindOfNotificationTurnedOffIsToldWithoutTheRingtoneItIsNumberedAfter() {
        val notifications = service<NotificationManager>()
        fun channel(id: String, importance: Int) = notifications.createNotificationChannel(NotificationChannel(id, "Alice", importance))
        channel("voicemail_1a2b3c4d_v2", NotificationManager.IMPORTANCE_NONE)
        channel("missed_calls", NotificationManager.IMPORTANCE_NONE)
        channel("calls", NotificationManager.IMPORTANCE_HIGH)
        val allowed = told("allowed")
        assertTrue(allowed, ", notifications of voicemail_v2 turned off" in allowed)
        assertTrue(allowed, ", notifications of missed_calls turned off" in allowed)
        assertFalse(allowed, "of calls turned off" in allowed)
    }

    @Test
    fun permissionsAreSortedIntoGivenAndRefused() {
        grant(Manifest.permission.READ_CONTACTS, Manifest.permission.RECORD_AUDIO)
        val (given, refused) = told("permissions").split("; REFUSED ")
        assertEquals("given READ_CONTACTS, RECORD_AUDIO", given)
        assertTrue(refused, listOf("WRITE_CONTACTS", "CALL_PHONE", "BLUETOOTH_CONNECT", "POST_NOTIFICATIONS").all { it in refused.split(", ") })
        assertFalse(refused, "READ_CONTACTS" in refused.split(", "))
        val all = PhoneReport.allowedAndPermissions(app)
        assertEquals(true, all["READ_CONTACTS"])
        assertEquals(false, all["CALL_PHONE"])
        assertEquals(false, all["default phone app"])
    }

    @Test
    @Config(sdk = [31])
    fun aPermissionThisAndroidDoesNotKnowIsNotToldRefused() {
        assertFalse(told("permissions"), "POST_NOTIFICATIONS" in told("permissions"))
        assertTrue(told("permissions"), "BLUETOOTH_CONNECT" in told("permissions"))
    }

    @Test
    fun theBatteryAndWhatThePhoneDoesToSpareIt() {
        shadowOf(service<BatteryManager>()).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 42)
        shadowOf(service<UsageStatsManager>()).setCurrentAppStandbyBucket(UsageStatsManager.STANDBY_BUCKET_RARE)
        assertEquals("42 %, restricted by the user no, standby rare, battery saver off", told("battery"))
        shadowOf(service<BatteryManager>()).setIsCharging(true)
        shadowOf(service<ActivityManager>()).setBackgroundRestricted(true)
        shadowOf(service<PowerManager>()).setIsPowerSaveMode(true)
        assertEquals("42 %, charging, restricted by the user yes, standby rare, battery saver on", told("battery"))
    }

    @Test
    fun theSound() {
        val audio = service<AudioManager>()
        audio.setStreamVolume(AudioManager.STREAM_RING, 3, 0)
        audio.setStreamVolume(AudioManager.STREAM_VOICE_CALL, 2, 0)
        audio.mode = AudioManager.MODE_IN_CALL
        val speaker = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build()
        val earpiece = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE).build()
        shadowOf(audio).setOutputDevices(listOf(speaker, speaker, earpiece))
        shadowOf(audio).setAvailableCommunicationDevices(listOf(earpiece))
        val sound = told("sound")
        assertTrue(sound, sound.startsWith("ringer sound, Do Not Disturb off, volumes: ringing 3/${audio.getStreamMaxVolume(AudioManager.STREAM_RING)}, calls 2/"))
        assertTrue(sound, sound.endsWith(", mode in call, outputs: speaker, earpiece, for calls: earpiece"))
    }

    @Test
    fun theEarSensor() {
        assertTrue(told("sensors"), told("sensors").startsWith("proximity: none; screen off at the ear no; accelerometer no"))
        shadowOf(service<SensorManager>()).addSensor(SensorBuilder.newBuilder().setName("Example ear").setType(Sensor.TYPE_PROXIMITY).build())
        shadowOf(service<PowerManager>()).setIsWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, true)
        val sensors = told("sensors")
        assertTrue(sensors, sensors.startsWith("proximity: Example ear ("))
        assertTrue(sensors, "does not wake the phone; screen off at the ear yes" in sensors)
    }

    @Test
    fun theSimsAreToldByTheirPlaceAlone() {
        grant(Manifest.permission.READ_PHONE_STATE)
        shadowOf(service<SubscriptionManager>()).setReadPhoneStatePermission(true)
        setSubscriptions(subscription(5, 0, "Alice perso", Color.RED), subscription(6, 1, "Alice pro", Color.BLUE))
        val telephony = service<TelephonyManager>()
        shadowOf(telephony).setTelephonyManagerForSubscriptionId(5, telephony)
        shadowOf(telephony).setTelephonyManagerForSubscriptionId(6, telephony)
        shadowOf(telephony).setServiceState(ServiceStateBuilder.newBuilder().setVoiceRegState(ServiceState.STATE_IN_SERVICE).build())
        val sims = told("sims")
        assertTrue(sims, sims.startsWith("SIM 1 card, in service, calls over network type "))
        assertTrue(sims, ", SIM 2 card, in service, " in sims)
        assertTrue(sims, sims.endsWith(" places, airplane mode off"))
        assertFalse(sims, "Alice" in sims)
    }

    @Test
    fun aPartThePhoneRefusesLeavesTheOthers() {
        shadowOf(service<SubscriptionManager>()).setReadPhoneStatePermission(false)
        assertTrue(told("sims"), told("sims").startsWith("not told, SecurityException"))
        assertEquals("none", told("calls"))
    }

    @Test
    fun theCallsAreToldByTheirState() {
        val first = auk.phone.rings("0612345678")
        auk.phone.move(first, Call.STATE_ACTIVE)
        auk.phone.move(first, Call.STATE_HOLDING)
        auk.phone.rings("0698765432")
        assertTrue(told("calls"), Regex("call \\d+ on hold, call \\d+ ringing").matches(told("calls")))
    }

    @Test
    fun aSettingShowsItsValueOnlyWhenThatIsASwitchOrAChoice() {
        val prefs = auk.get<PreferenceManager>()
        prefs.setBoolean(PreferenceManager.KEY_AMOLED_MODE, true)
        prefs.setInt(PreferenceManager.KEY_REDIAL_DELAY, 7)
        prefs.setString(PreferenceManager.KEY_VOICEMAIL_NUMBER, "888")
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NAME, "")
        prefs.setBottomNavOrder(listOf(2, 0, 1))
        prefs.setLastUsedNumber("alice-1", "0612345678")
        prefs.setLastUsedNumber("alice-2", "0698765432")
        val settings = told("settings changed from the start").split(' ')
        assertTrue("$settings", listOf("amoled_mode=true", "redial_delay=7", "voicemail_number=set", "fake_call_name=empty").all { it in settings })
        assertTrue("$settings", settings.any { it.startsWith("${PreferenceManager.KEY_BOTTOM_NAV_ORDER}=2") })
        assertEquals("how many there are is not told either", 1, settings.count { it == "last_used_number_…=set" })
        assertEquals(settings.sorted(), settings)
    }
}

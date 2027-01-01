package auk.dialer.vroot.controller.journal

import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.LocaleList
import android.provider.CallLog.Calls
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import android.telephony.ServiceState
import android.view.Display
import auk.dialer.vroot.controller.util.PreferenceManager
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.AudioDeviceInfoBuilder

/** The words the journal has for the phone's numbers: one it has no word for is of no use to its reader. */
@RunWith(RobolectricTestRunner::class)
class NamesTest {
    /** All of [values] told, in words and each in its own. */
    private fun assertTold(told: (Int) -> String, values: Iterable<Int>) {
        val names = values.associateWith(told)
        for ((value, name) in names) assertFalse("$value is told as \"$name\"", name.any(Char::isDigit) || name.isBlank())
        assertEquals("$names", names.size, names.values.distinct().size)
    }

    @Test
    fun everyStateOfThePhoneHasItsWord() {
        assertTold(::displayState, listOf(Display.STATE_ON, Display.STATE_OFF, Display.STATE_DOZE))
        assertTold(
            ::importance,
            listOf(
                RunningAppProcessInfo.IMPORTANCE_FOREGROUND, RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE, RunningAppProcessInfo.IMPORTANCE_TOP_SLEEPING,
                RunningAppProcessInfo.IMPORTANCE_VISIBLE, RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE, RunningAppProcessInfo.IMPORTANCE_SERVICE, RunningAppProcessInfo.IMPORTANCE_CACHED
            )
        )
        assertTold(::standby, listOf(5) + (UsageStatsManager.STANDBY_BUCKET_ACTIVE..UsageStatsManager.STANDBY_BUCKET_RARE step 10) + UsageStatsManager.STANDBY_BUCKET_RESTRICTED)
        assertTold(::audioMode, AudioManager.MODE_NORMAL..AudioManager.MODE_CALL_SCREENING)
        assertTold(::ringer, AudioManager.RINGER_MODE_SILENT..AudioManager.RINGER_MODE_NORMAL)
        assertTold(::doNotDisturb, NotificationManager.INTERRUPTION_FILTER_ALL..NotificationManager.INTERRUPTION_FILTER_ALARMS)
        assertTold(::stream, (AudioManager.STREAM_VOICE_CALL..AudioManager.STREAM_NOTIFICATION) + AudioManager.STREAM_DTMF + AudioManager.STREAM_ACCESSIBILITY)
        assertTold(::exitReason, ApplicationExitInfo.REASON_EXIT_SELF..ApplicationExitInfo.REASON_OTHER)
        assertTold({ serviceState(it) }, ServiceState.STATE_IN_SERVICE..ServiceState.STATE_POWER_OFF)
        assertTold(::tabName, listOf(PreferenceManager.TAB_RECENTS, PreferenceManager.TAB_CONTACTS, PreferenceManager.TAB_FAVORITES, PreferenceManager.TAB_VOICEMAIL, PreferenceManager.TAB_RECORDINGS))
    }

    @Test
    fun everyStateOfACallHasItsWord() {
        assertTold(
            ::callState,
            (Call.STATE_NEW..Call.STATE_ACTIVE) + (Call.STATE_DISCONNECTED..Call.STATE_SIMULATED_RINGING)
        )
        assertTold(::direction, Call.Details.DIRECTION_UNKNOWN..Call.Details.DIRECTION_OUTGOING)
        assertTold(::blockReason, Calls.BLOCK_REASON_NOT_BLOCKED..Calls.BLOCK_REASON_NOT_IN_CONTACTS)
        assertTold(::presentation, TelecomManager.PRESENTATION_ALLOWED..TelecomManager.PRESENTATION_PAYPHONE)
        assertTold(
            { ending(DisconnectCause(it)) },
            (DisconnectCause.UNKNOWN..DisconnectCause.CALL_PULLED) - DisconnectCause.CONNECTION_MANAGER_NOT_SUPPORTED
        )
    }

    @Test
    fun everyWayOfHearingHasItsWord() {
        val kinds = listOf(
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX
        )
        assertTold({ audioDevice(AudioDeviceInfoBuilder.newBuilder().setType(it).build()) }, kinds)
        assertEquals("Bluetooth media", audioDevice(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build()))
    }

    // The ones a mix-up of which would send the reader the wrong way.
    @Test
    fun theWordsAreTheRightOnes() {
        assertEquals("silent", ringer(AudioManager.RINGER_MODE_SILENT))
        assertEquals("sound", ringer(AudioManager.RINGER_MODE_NORMAL))
        assertEquals("off", doNotDisturb(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertEquals("on, nothing gets through", doNotDisturb(NotificationManager.INTERRUPTION_FILTER_NONE))
        assertEquals("off", displayState(Display.STATE_OFF))
        assertEquals("on", displayState(Display.STATE_ON))
        assertEquals("hung up here", ending(DisconnectCause(DisconnectCause.LOCAL)))
        assertEquals("hung up at the other end", ending(DisconnectCause(DisconnectCause.REMOTE)))
        assertEquals("declined", ending(DisconnectCause(DisconnectCause.REJECTED)))
        assertEquals("busy, network reason: USER_BUSY", ending(DisconnectCause(DisconnectCause.BUSY, "", "", "USER_BUSY")))
        assertEquals("no cause given", ending(null))
        assertEquals("the contact is set to go to voicemail", blockReason(Calls.BLOCK_REASON_DIRECT_TO_VOICEMAIL))
        assertEquals("shown", presentation(TelecomManager.PRESENTATION_ALLOWED))
        assertEquals("hidden", presentation(TelecomManager.PRESENTATION_RESTRICTED))
        assertEquals("incoming", direction(Call.Details.DIRECTION_INCOMING))
        assertEquals("outgoing", direction(Call.Details.DIRECTION_OUTGOING))
        assertEquals("on hold", callState(Call.STATE_HOLDING))
        assertEquals("active", callState(Call.STATE_ACTIVE))
        assertEquals("it crashed", exitReason(ApplicationExitInfo.REASON_CRASH))
        assertEquals("it did not answer (ANR)", exitReason(ApplicationExitInfo.REASON_ANR))
        assertEquals("the phone was short of memory", exitReason(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals("without service", serviceState(ServiceState.STATE_OUT_OF_SERVICE))
        assertEquals("unknown", serviceState(null))
    }

    @Test
    fun whatIsNotKnownKeepsItsNumber() {
        for (told in listOf(::audioMode, ::stream, ::exitReason, ::callState, ::importance, ::standby, ::ringer, ::doNotDisturb, ::presentation, ::blockReason, ::tabName)) {
            assertTrue("${told.name}: ${told(987)}", "987" in told(987))
        }
    }

    @Test
    fun theScreenIsToldWithAllThatShapesIt() {
        val phone = Configuration().apply {
            screenWidthDp = 411; screenHeightDp = 891; densityDpi = 420; fontScale = 1.15f
            orientation = Configuration.ORIENTATION_PORTRAIT; uiMode = Configuration.UI_MODE_NIGHT_YES
            setLocales(LocaleList(Locale.FRANCE))
        }
        assertEquals("411x891 dp, portrait, density 420, text x1.15, dark, language fr-FR", display(phone))
        phone.orientation = Configuration.ORIENTATION_LANDSCAPE
        phone.uiMode = Configuration.UI_MODE_NIGHT_NO
        assertEquals("411x891 dp, landscape, density 420, text x1.15, light, language fr-FR", display(phone))
    }
}

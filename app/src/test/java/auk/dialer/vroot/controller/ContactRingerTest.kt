package auk.dialer.vroot.controller

import android.media.AudioAttributes
import android.media.AudioManager
import android.os.VibrationAttributes
import android.telecom.TelecomManager
import auk.dialer.vroot.controller.util.vibrator
import auk.dialer.vroot.testing.FakeRingtone
import auk.dialer.vroot.testing.FakeRingtones
import auk.dialer.vroot.testing.app
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowTelecomManager

/** The app ringing by itself, where Telecom cannot. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [FakeRingtones::class, FakeRingtone::class])
class ContactRingerTest {
    private val ringer = ContactRinger(app)
    private val audio = app.getSystemService(AudioManager::class.java)
    private val vibrator = shadowOf(app.vibrator)
    private val hers = "content://media/ringtones/7"

    @Before
    fun setUp() {
        FakeRingtones.last = null
        FakeRingtones.failure = null
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        audio.setStreamVolume(AudioManager.STREAM_RING, 5, 0)
    }

    @Test
    fun theContactsRingtonePlaysOverAndOverUntilStopped() {
        assertFalse(ringer.isRinging)
        ringer.start(hers)
        val ringtone = FakeRingtones.last!!
        assertEquals(hers, ringtone.uri.toString())
        assertTrue(ringtone.playing && ringtone.loops && ringer.isRinging)
        assertEquals("as loud as the phone rings", AudioAttributes.USAGE_NOTIFICATION_RINGTONE, ringtone.usage)
        ringer.stop()
        assertFalse(ringtone.playing || ringer.isRinging || vibrator.isVibrating)
    }

    @Test
    fun anotherCallTakesThePlaceOfTheFirst() {
        ringer.start(hers)
        val first = FakeRingtones.last!!
        ringer.start("content://media/ringtones/8")
        assertFalse(first.playing)
        assertTrue(FakeRingtones.last!!.playing)
    }

    // The phone's own setting for the vibration of calls then decides.
    private fun assertAsForACall() =
        assertEquals(VibrationAttributes.USAGE_RINGTONE, (vibrator.vibrationAttributesFromLastVibration as VibrationAttributes).usage)

    @Test
    fun itVibratesAlongAgainAndAgain() {
        ringer.start(hers)
        assertTrue(vibrator.isVibrating)
        assertEquals("from its start", 0, vibrator.repeat)
        assertAsForACall()
    }

    @Test
    @Config(sdk = [31])
    fun onAnOlderPhoneItVibratesAsForACallToo() {
        ringer.start("")
        assertTrue(vibrator.isVibrating)
        assertAsForACall()
    }

    @Test
    fun aContactWithoutARingtoneOnlyVibrates() {
        ringer.start("")
        assertNull(FakeRingtones.last)
        assertTrue(vibrator.isVibrating && ringer.isRinging)
    }

    @Test
    fun onVibrateThePhoneMakesNoSound() {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        ringer.start(hers)
        assertNull(FakeRingtones.last)
        assertTrue(vibrator.isVibrating)
    }

    @Test
    fun onSilentItDoesNothingAtAll() {
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        ringer.start(hers)
        assertNull(FakeRingtones.last)
        assertFalse(vibrator.isVibrating || ringer.isRinging)
    }

    @Test
    fun withTheVolumeAtNothingItOnlyVibrates() {
        audio.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        ringer.start(hers)
        assertNull(FakeRingtones.last)
        assertTrue(vibrator.isVibrating)
    }

    @Test
    fun aRingtoneThatCannotBeReadStillVibrates() {
        FakeRingtones.failure = SecurityException("not yours")
        ringer.start(hers)
        assertTrue(vibrator.isVibrating && ringer.isRinging)
        ringer.stop()
        assertFalse(ringer.isRinging)
    }

    @Test
    fun onATabletWithoutVibrationItRingsAlone() {
        vibrator.setHasVibrator(false)
        ringer.start(hers)
        assertTrue(FakeRingtones.last!!.playing)
        assertFalse(vibrator.isVibrating)
        ringer.stop()
        ringer.start("")
        assertFalse("nothing at all to do", ringer.isRinging)
    }

    @Test
    fun theQuietItAskedForItselfIsNotTheUsers() {
        assertFalse("nothing was asked", ringer.isOwnSilenceEcho())
        ringer.start(hers)
        assertTrue(ringer.isOwnSilenceEcho())
        assertFalse("the next one is the user's", ringer.isOwnSilenceEcho())
        ringer.start(hers)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        assertFalse("too late to be an echo", ringer.isOwnSilenceEcho())
    }

    @Test
    @Config(shadows = [FakeRingtones::class, FakeRingtone::class, DeafTelecom::class])
    fun whenThePhoneRefusesToBeSilencedOnlyOneOfThemRings() {
        ringer.start(hers)
        assertNull(FakeRingtones.last)
        assertFalse(ringer.isRinging || vibrator.isVibrating)
    }

    @Implements(TelecomManager::class)
    class DeafTelecom : ShadowTelecomManager() {
        @Implementation
        public override fun silenceRinger(): Unit = throw SecurityException("not the default phone app")
    }
}

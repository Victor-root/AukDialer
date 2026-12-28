package auk.dialer.vroot.controller.util

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import auk.dialer.vroot.testing.app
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
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class SpeechPlayerTest {
    private data class Shown(val id: String?, val playing: Boolean, val position: Int, val duration: Int)

    private lateinit var shown: Shown
    private val errors = mutableListOf<String>()
    private var unavailable = 0
    private var updates = 0
    private val made = mutableListOf<ShadowMediaPlayer>()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val speaker = device(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
    private val earpiece = device(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
    private val player = SpeechPlayer<String>(
        app, onUpdate = { id, playing, position, duration -> shown = Shown(id, playing, position, duration); updates++ },
        onError = { errors += it }, onAudioUnavailable = { unavailable++ }
    )

    private fun device(type: Int) = AudioDeviceInfoBuilder.newBuilder().setType(type).build()

    @Before
    fun setUp() {
        ShadowMediaPlayer.setCreateListener { _, shadow -> made += shadow }
        shadowOf(audio).setAvailableCommunicationDevices(listOf(speaker, earpiece))
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, true)
    }

    private fun recording(name: String, seconds: Int = 10): Uri {
        val file = File(app.cacheDir, name).apply { writeText("audio") }
        val uri = Uri.fromFile(file)
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(app, uri), ShadowMediaPlayer.MediaInfo(seconds * 1000, 0))
        return uri
    }

    private fun pass(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun aRecordingPlaysThroughTheSpeakerAndTellsHowFarItIs() {
        player.toggle("a", recording("a"))
        pass()
        assertTrue(shown.playing)
        assertEquals("a" to 10_000, shown.id to shown.duration)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, audio.mode)
        assertEquals(speaker, audio.communicationDevice)
        assertEquals("the one sound that can go to the earpiece", AudioAttributes.USAGE_VOICE_COMMUNICATION, made.single().audioAttributes.usage)
        pass(3000)
        assertTrue("${shown.position}", shown.position in 2700..3000)
    }

    @Test
    fun aSecondTapPausesAndAThirdGoesOn() {
        val uri = recording("a")
        player.toggle("a", uri)
        pass(3000)
        player.toggle("a", uri)
        assertFalse(shown.playing)
        val paused = shown.position
        assertEquals("the phone gets its sound back", AudioManager.MODE_NORMAL, audio.mode)
        assertNull(audio.communicationDevice)
        val told = updates
        pass(1000)
        assertEquals(paused, shown.position)
        assertEquals("the screen is left alone while paused", told, updates)
        player.toggle("a", uri)
        pass(1000)
        assertTrue(shown.playing && shown.position > paused)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, audio.mode)
        assertEquals("the same player", 1, made.size)
    }

    @Test
    fun atItsEndARecordingIsReadyToPlayAgain() {
        player.toggle("a", recording("a"))
        pass(11_000)
        assertEquals("a" to false, shown.id to shown.playing)
        assertEquals("back at its start", 0, made.single().currentPositionRaw)
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        assertTrue(shadowOf(audio).lastAbandonedAudioFocusRequest != null)
        val told = updates
        pass(1000)
        assertEquals(told, updates)
    }

    @Test
    fun anotherRecordingTakesOver() {
        player.toggle("a", recording("a"))
        pass(1000)
        player.toggle("b", recording("b", 20))
        pass()
        assertEquals("b" to 20_000, shown.id to shown.duration)
        assertEquals(ShadowMediaPlayer.State.END, made[0].state)
        assertEquals(ShadowMediaPlayer.State.STARTED, made[1].state)
    }

    @Test
    fun aTapWhileItLoadsDoesNotStartItTwice() {
        val uri = recording("a")
        player.toggle("a", uri)
        assertEquals(Shown("a", false, 0, 0), shown)
        player.toggle("a", uri)
        player.seekTo(500)
        pass()
        assertEquals(1, made.size)
        assertTrue(shown.playing)
    }

    @Test
    fun theBarMovesTheRecording() {
        player.toggle("a", recording("a"))
        pass()
        player.seekTo(7000)
        pass(300)
        assertTrue("${shown.position}", shown.position in 7000..7300)
        player.toggle("a", recording("a"))
        val told = updates
        player.seekTo(2000)
        assertEquals("paused, it is told too", told + 1, updates)
    }

    @Test
    fun theSoundChangesSideWhileItPlays() {
        player.setSpeakerOn(false)
        assertNull("nothing plays yet", audio.communicationDevice?.takeIf { it == earpiece })
        player.toggle("a", recording("a"))
        pass()
        assertEquals(earpiece, audio.communicationDevice)
        player.setSpeakerOn(true)
        assertEquals(speaker, audio.communicationDevice)
    }

    @Test
    fun atTheEarTheScreenGoesOffOnlyWhileItPlays() {
        val uri = recording("a")
        player.setSpeakerOn(false)
        player.toggle("a", uri)
        pass()
        val lock = ShadowPowerManager.getLatestWakeLock()
        assertTrue(lock.isHeld)
        player.setSpeakerOn(true)
        assertFalse(lock.isHeld)
        player.setSpeakerOn(false)
        assertTrue(lock.isHeld)
        player.toggle("a", uri)
        assertFalse(lock.isHeld)
        player.toggle("a", uri)
        pass()
        assertTrue(lock.isHeld)
        player.release()
        assertFalse(lock.isHeld)
    }

    @Test
    fun theSideChosenWhilePausedIsTheOneItGoesOnWith() {
        val uri = recording("a")
        player.toggle("a", uri)
        pass(1000)
        player.toggle("a", uri)
        player.setSpeakerOn(false)
        assertNull(audio.communicationDevice)
        player.toggle("a", uri)
        assertEquals(earpiece, audio.communicationDevice)
        assertTrue(shown.playing)
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test
    fun theScreenComesBackAtTheEndAndWhenAnotherAppTakesTheSound() {
        val uri = recording("a")
        player.setSpeakerOn(false)
        player.toggle("a", uri)
        pass(1000)
        val lock = ShadowPowerManager.getLatestWakeLock()
        shadowOf(audio).lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(lock.isHeld)
        player.toggle("a", uri)
        assertTrue(lock.isHeld)
        pass(11_000)
        assertFalse(shown.playing)
        assertFalse(lock.isHeld)
    }

    @Test
    fun aPhoneWithoutTheSensorPlaysAllTheSame() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, false)
        ShadowPowerManager.clearWakeLocks()
        player.setSpeakerOn(false)
        player.toggle("a", recording("a"))
        pass()
        assertTrue(shown.playing)
        assertNull(ShadowPowerManager.getLatestWakeLock())
    }

    @Test
    fun anotherAppsSoundPausesIt() {
        for (loss in listOf(AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)) {
            player.release()
            player.toggle("a", recording("a"))
            pass(1000)
            shadowOf(audio).lastAudioFocusRequest.listener.onAudioFocusChange(loss)
            assertFalse(shown.playing)
            assertEquals(AudioManager.MODE_NORMAL, audio.mode)
            val told = updates
            pass(1000)
            assertEquals("the screen is left alone", told, updates)
        }
    }

    @Test
    fun duringACallNothingPlays() {
        shadowOf(audio).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        player.toggle("a", recording("a"))
        pass()
        assertEquals("a" to false, shown.id to shown.playing)
        assertEquals("the call's sound is left alone", AudioManager.MODE_NORMAL, audio.mode)
        player.release()
        val uri = recording("b")
        player.toggle("b", uri)
        pass(1000)
        player.toggle("b", uri)
        shadowOf(audio).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        player.toggle("b", uri)
        pass()
        assertFalse("nor goes on", shown.playing)
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
    }

    @Test
    fun releasedItForgetsEverything() {
        player.toggle("a", recording("a"))
        pass(1000)
        player.release()
        assertEquals(Shown(null, false, 0, 0), shown)
        assertEquals(ShadowMediaPlayer.State.END, made.single().state)
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        pass(1000)
        assertEquals(Shown(null, false, 0, 0), shown)
    }

    @Test
    fun aRecordingWhoseFileIsGoneIsSaidToBe() {
        player.toggle("a", Uri.parse("file:///nowhere"))
        assertEquals(1, unavailable)
        assertTrue(errors.isEmpty() && made.isEmpty())
    }

    @Test
    fun aFileThatDoesNotPlayIsReported() {
        val uri = recording("a")
        player.toggle("a", uri)
        pass()
        made.single().invokeErrorListener(1, -1004)
        assertEquals(listOf("MediaPlayer error: 1/-1004"), errors)
        assertNull(shown.id)

        val broken = recording("b")
        ShadowMediaPlayer.addException(DataSource.toDataSource(app, broken), java.io.IOException("gone"))
        player.toggle("b", broken)
        assertEquals(1, unavailable)
        val refused = recording("c")
        ShadowMediaPlayer.addException(DataSource.toDataSource(app, refused), RuntimeException("no"))
        player.toggle("c", refused)
        assertEquals("no", errors.last())
    }

    @Test
    @Config(sdk = [30])
    fun beforeAndroid12TheSpeakerIsSwitchedTheOldWay() {
        player.toggle("a", recording("a"))
        pass()
        @Suppress("DEPRECATION")
        assertTrue(audio.isSpeakerphoneOn)
        player.setSpeakerOn(false)
        @Suppress("DEPRECATION")
        assertFalse(audio.isSpeakerphoneOn)
        player.release()
        assertEquals(AudioManager.MODE_NORMAL, audio.mode)
    }
}

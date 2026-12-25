package auk.dialer.vroot.controller.fakecall

import android.os.Build
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.annotation.RequiresApi
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.displayState

/**
 * Hears the volume buttons while the screen is off, as in a pocket: Android then hides them from
 * accessibility services and only offers them to whatever plays sound. A session that plays nothing
 * stands in for it, and only while there is no sound and no call the buttons could be meant for.
 */
class ScreenOffVolumeButtons(
    private val context: Context,
    private val onDown: (VolumeButton) -> Unit,
    private val onUp: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    private val awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AukDialer:volume_gesture")

    private var session: MediaSession? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = update()
    }
    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = update()
    }
    private var stopWatchingMode: (() -> Unit)? = null

    fun start() {
        context.registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) })
        audio.registerAudioPlaybackCallback(playback, handler)
        // Before Android 12 nothing tells of the mode alone: a call then shows by its ringing or the screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) stopWatchingMode = watchMode()
        update()
    }

    fun stop() {
        context.unregisterReceiver(screen)
        audio.unregisterAudioPlaybackCallback(playback)
        stopWatchingMode?.invoke()
        close()
    }

    // Kept whole: older versions crash on merely meeting the listener's type.
    @RequiresApi(Build.VERSION_CODES.S)
    private fun watchMode(): () -> Unit {
        val listener = AudioManager.OnModeChangedListener { update() }
        audio.addOnModeChangedListener(context.mainExecutor, listener)
        return { audio.removeOnModeChangedListener(listener) }
    }

    private fun update() {
        val playing = audio.activePlaybackConfigurations.any { it.audioAttributes.volumeControlStream == AudioManager.STREAM_MUSIC }
        val wanted = !power.isInteractive && !playing && audio.mode == AudioManager.MODE_NORMAL
        if (wanted) open() else close()
    }

    private fun open() {
        if (session != null) return
        Journal.note { "volume buttons: listened to with the screen off" }
        session = MediaSession(context, "AukDialer volume buttons").apply {
            setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 0, 0) {
                override fun onAdjustVolume(direction: Int) = heard(direction)
            })
            // Without one, even empty, the buttons are not handed over.
            setCallback(object : MediaSession.Callback() {}, handler)
            // Enough to be offered the buttons, without passing for a player on a car or a headset.
            setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_CONNECTING, 0, 0f).build())
            isActive = true
        }
    }

    private fun close() {
        session?.release() ?: return
        session = null
        Journal.note { "volume buttons: no longer listened to with the screen off" }
    }

    /** [direction] is that of the button going down, and 0 for one let go. */
    private fun heard(direction: Int) {
        Journal.note { "volume buttons: Android offers one, direction $direction, screen ${displayState(display.state)}" }
        // On an always-on display the service sees them too.
        if (display.state != Display.STATE_OFF) return
        // The phone would go back to sleep before the end of the gesture.
        awake.acquire(GESTURE_MS)
        when {
            direction > 0 -> onDown(VolumeButton.Up)
            direction < 0 -> onDown(VolumeButton.Down)
            else -> onUp()
        }
    }

    private companion object {
        const val GESTURE_MS = 3_000L
    }
}

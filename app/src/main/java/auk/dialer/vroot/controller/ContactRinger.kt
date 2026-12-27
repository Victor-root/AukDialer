package auk.dialer.vroot.controller

import android.annotation.SuppressLint
import auk.dialer.vroot.controller.util.vibrator
import auk.dialer.vroot.controller.journal.ringer
import auk.dialer.vroot.controller.journal.Journal
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.telecom.TelecomManager

/**
 * Rings for a fake call, and for an incoming one in the two cases Telecom cannot handle from the contacts database:
 * a contact set to no ringtone (Telecom plays a fallback ring for an empty ringtone), and a private
 * contact, which Telecom never sees. Telecom's own ringer is silenced and this one takes over,
 * playing the contact's ringtone, or nothing, and vibrating as the phone settings allow.
 */
class ContactRinger(private val context: Context) {
    private var ringtone: Ringtone? = null
    private var vibrating = false
    private var ownSilenceAt = 0L

    val isRinging: Boolean get() = ringtone != null || vibrating

    /** [ringtoneUri] empty means silent. */
    fun start(ringtoneUri: String) {
        stop()
        ownSilenceAt = SystemClock.elapsedRealtime()
        if (!silenceTelecomRinger(context)) return

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val ringerMode = audioManager.ringerMode
        Journal.note { "ringing: by the app, ringer ${ringer(ringerMode)}, volume ${audioManager.getStreamVolume(AudioManager.STREAM_RING)}, ${if (ringtoneUri.isEmpty()) "no ringtone" else "with a ringtone"}" }

        if (ringtoneUri.isNotEmpty() && ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            audioManager.getStreamVolume(AudioManager.STREAM_RING) > 0
        ) {
            ringtone = try {
                RingtoneManager.getRingtone(context, Uri.parse(ringtoneUri))?.apply {
                    audioAttributes = RingtoneAudio
                    isLooping = true
                    play()
                }
            } catch (e: Exception) {
                Journal.failed(e) { "ringing" }
                null
            }
        }

        // A ringtone-usage vibration follows the phone's ring vibration setting on its own: the
        // system mutes it when that setting is off, as it does for Telecom's.
        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            val vibrator = context.vibrator
            if (vibrator.hasVibrator()) {
                val waveform = VibrationEffect.createWaveform(longArrayOf(0, 1000, 1000), 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    vibrator.vibrate(waveform, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_RINGTONE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(waveform, RingtoneAudio)
                }
                vibrating = true
            }
        }
    }

    /**
     * Telecom tells every in-call app to go quiet when the ringer is silenced, including after the
     * silencing [start] asks for itself. That echo is not the user and must not stop this ringer.
     */
    fun isOwnSilenceEcho(): Boolean {
        val echo = ownSilenceAt != 0L && SystemClock.elapsedRealtime() - ownSilenceAt < OWN_SILENCE_ECHO_MS
        ownSilenceAt = 0L
        return echo
    }

    fun stop() {
        ringtone?.stop()
        ringtone = null
        if (vibrating) {
            context.vibrator.cancel()
            vibrating = false
        }
    }

    private companion object {
        const val OWN_SILENCE_ECHO_MS = 2000L
        val RingtoneAudio: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}

/** Stops Telecom's own ringer. False when it refuses. */
@SuppressLint("MissingPermission") // Telecom lets the default phone app do it without the permission.
fun silenceTelecomRinger(context: Context): Boolean = try {
    (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).silenceRinger()
    true
} catch (e: SecurityException) {
    Journal.failed(e) { "ringing: silencing the phone" }
    false
}

package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.journal.Journal
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import auk.dialer.vroot.controller.util.PreferenceManager
import java.io.IOException
import org.koin.android.ext.android.inject

/** The line fake calls come in on. See [FakeCalls]. */
class FakeCallConnectionService : ConnectionService() {
    private val fakeCalls: FakeCalls by inject()
    private val audio: FakeCallAudio by inject()
    private val prefs: PreferenceManager by inject()

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection = FakeConnection().apply {
        setAddress(request.address, TelecomManager.PRESENTATION_ALLOWED)
        setCallerDisplayName(fakeCalls.callerName, TelecomManager.PRESENTATION_ALLOWED)
        connectionCapabilities =
            Connection.CAPABILITY_HOLD or Connection.CAPABILITY_SUPPORT_HOLD or Connection.CAPABILITY_MUTE
        audioModeIsVoip = true
        setRinging()
    }

    override fun onCreateIncomingConnectionFailed(connectionManagerPhoneAccount: PhoneAccountHandle?, request: ConnectionRequest?) {
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
        Journal.note { "fake line: call refused by Telecom" }
    }

    /**
     * Android 17 binds a second time while a call is answered and lets go 5 seconds later, on which
     * the default ends every call. They end with the service instead, once nothing is bound to it.
     */
    override fun onUnbind(intent: Intent?): Boolean {
        Journal.note { "fake line: a binding ended" }
        return false
    }

    override fun onDestroy() {
        allConnections.forEach { it.onDisconnect() }
        super.onDestroy()
    }

    private inner class FakeConnection : Connection() {
        private val handler = Handler(Looper.getMainLooper())
        private var player: MediaPlayer? = null

        init {
            // The caller gives up, as a real one would. Not a missed call: it would lead to a call
            // log that knows nothing of it.
            handler.postDelayed({
                Journal.note { "fake line: rang too long" }
                end(DisconnectCause.CANCELED)
            }, RING_TIMEOUT_MS)
        }

        override fun onAnswer(videoState: Int) {
            Journal.note { "fake line: onAnswer" }
            handler.removeCallbacksAndMessages(null)
            setActive()
        }

        override fun onReject(rejectReason: Int) = onReject()

        // Android 10 gives no reason, nor does a refusal that comes from another device.
        override fun onReject() {
            Journal.note { "fake line: onReject" }
            end(DisconnectCause.REJECTED)
        }

        override fun onDisconnect() {
            Journal.note { "fake line: onDisconnect" }
            end(DisconnectCause.LOCAL)
        }

        override fun onAbort() {
            Journal.note { "fake line: onAbort" }
            end(DisconnectCause.CANCELED)
        }

        override fun onHold() = setOnHold()

        override fun onUnhold() = setActive()

        override fun onStateChanged(state: Int) {
            Journal.note { "fake line: ${stateToString(state)}" }
            when (state) {
                STATE_ACTIVE -> speak()
                STATE_HOLDING -> player?.pause()
            }
        }

        /** The caller's voice, on the call's own audio: it follows the earpiece, the speaker and the call volume. */
        private fun speak() {
            player?.let {
                it.start()
                return
            }
            val file = audio.file
            Journal.note { "fake line: the caller ${if (file == null) "says nothing, no audio is set" else "speaks"}" }
            if (file == null) return
            val voice = MediaPlayer()
            player = voice
            try {
                voice.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                voice.setDataSource(file.path)
                voice.isLooping = prefs.getBoolean(PreferenceManager.KEY_FAKE_CALL_REPEAT, true)
                voice.setOnErrorListener { _, what, extra ->
                    Journal.note { "fake line: the caller's audio failed, $what $extra" }
                    release()
                    true
                }
                voice.prepare()
                voice.start()
            } catch (e: IOException) {
                Journal.failed(e) { "fake call" }
                release()
            }
        }

        private fun release() {
            player?.release()
            player = null
        }

        private fun end(cause: Int) {
            handler.removeCallbacksAndMessages(null)
            release()
            setDisconnected(DisconnectCause(cause))
            destroy()
        }
    }

    private companion object {
        const val RING_TIMEOUT_MS = 45_000L
    }
}

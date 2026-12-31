package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.journal.Journal
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.VoicemailContract
import android.telephony.CarrierConfigManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.NewestReading
import auk.dialer.vroot.controller.util.PerfLog
import auk.dialer.vroot.controller.util.SpeechPlayer
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import auk.dialer.vroot.modal.data.Voicemail
import auk.dialer.vroot.modal.data.VoicemailStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where setting the mailbox up with the carrier stands, from the request to a mailbox that has
 * answered, so the user learns whether it works rather than only that a request went out.
 */
sealed interface CarrierSetup {
    /** The request is out, the carrier has not answered yet. */
    data object Waiting : CarrierSetup

    /** The carrier knows the line and is switching the mailbox on, which can take minutes. */
    data object Activating : CarrierSetup

    /** The carrier sent the mailbox settings: the mailbox itself is being reached. */
    data object Checking : CarrierSetup

    /** The mailbox answered: visual voicemail works. */
    data object Working : CarrierSetup

    /** No answer from the carrier in the time it usually takes. */
    data object NoAnswer : CarrierSetup

    /** It does not work: why, or null when the request could not even be sent. */
    data class Failed(val reason: VoicemailStatus?) : CarrierSetup
}

data class PlaybackState(
    val playingId: Long? = null,
    val isPlaying: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0
)

class VoicemailViewModel(
    private val voicemailRepo: IVoicemailRepository,
    private val contentResolver: ContentResolver,
    context: Context
) : ViewModel() {

    private val _voicemails = MutableStateFlow<List<Voicemail>>(emptyList())
    // The messages being deleted, kept off the list until that is done. Read and written on the main thread.
    private val deleting = mutableSetOf<Long>()
    private val deleteFailedMessage = context.getString(R.string.voicemail_delete_failed)
    val voicemails: StateFlow<List<Voicemail>> = _voicemails.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _playback = MutableStateFlow(PlaybackState())
    val playback: StateFlow<PlaybackState> = _playback.asStateFlow()

    /** One-shot user-facing message, consumed by the screen's snackbar. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    // The message whose audio its app is downloading at our request, to play once it is down.
    private val _downloadingId = MutableStateFlow<Long?>(null)
    val downloadingId: StateFlow<Long?> = _downloadingId.asStateFlow()

    private val _audioUnavailable = MutableStateFlow(false)
    val audioUnavailable: StateFlow<Boolean> = _audioUnavailable.asStateFlow()

    /** Loudspeaker by default, as when playing back any recording. */
    private val _isSpeakerOn = MutableStateFlow(true)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _status = MutableStateFlow(VoicemailStatus.Ready)
    val status: StateFlow<VoicemailStatus> = _status.asStateFlow()

    private val _syncFailed = MutableStateFlow(false)
    val syncFailed: StateFlow<Boolean> = _syncFailed.asStateFlow()

    /**
     * A sync that worked and found nothing. New messages announce themselves by
     * appearing in the list, an empty result otherwise looks the same as a sync
     * that never ran.
     */
    private val _syncFoundNothing = MutableStateFlow(false)
    val syncFoundNothing: StateFlow<Boolean> = _syncFoundNothing.asStateFlow()

    private val player = SpeechPlayer<Long>(
        context = context.applicationContext,
        onUpdate = { playingId, isPlaying, positionMs, durationMs ->
            _playback.value = PlaybackState(playingId, isPlaying, positionMs, durationMs)
        },
        onError = {
            Journal.note { "voicemail: playback failed" }
            _message.value = context.getString(R.string.voicemail_playback_failed)
        },
        onAudioUnavailable = { _audioUnavailable.value = true },
    )

    private val appContext = context.applicationContext

    private val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            fetchVoicemails()
        }
    }

    /**
     * A SIM's carrier config arrives asynchronously and can land well after the
     * screen has already read it. Without this, a config that showed up late
     * would leave the app on the answer it reached while the SIM was still
     * coming up.
     */
    private val carrierConfigReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            registerSmsFilter()
            fetchVoicemails()
        }
    }

    init {
        try {
            contentResolver.registerContentObserver(
                VoicemailContract.Voicemails.CONTENT_URI,
                true,
                contentObserver,
            )
        } catch (e: SecurityException) {
            Journal.failed(e) { "voicemail" }
        }
        try {
            ContextCompat.registerReceiver(
                appContext,
                carrierConfigReceiver,
                IntentFilter(CarrierConfigManager.ACTION_CARRIER_CONFIG_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
        }
    }

    override fun onCleared() {
        super.onCleared()
        player.release()
        try {
            contentResolver.unregisterContentObserver(contentObserver)
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
        }
        try {
            appContext.unregisterReceiver(carrierConfigReceiver)
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
        }
    }

    fun isDefaultDialer(): Boolean = voicemailRepo.isDefaultDialer()

    fun fetchVoicemails() {
        viewModelScope.launch { load() }
    }

    private val readings = NewestReading()

    /**
     * Reads the rows and the status together, and only returns once both are
     * published. Callers that report a failure afterwards depend on that: acting
     * on a status that has not caught up yet describes the previous state.
     */
    private suspend fun load() {
        val reading = readings.start()
        val (status, rows) = withContext(Dispatchers.IO) {
            PerfLog.timed({ (state, messages) -> "voicemail: ${messages.size} messages read, $state" }) { voicemailRepo.getStatus() to voicemailRepo.getVoicemails() }
        }
        readings.show(reading) {
            _status.value = status
            // A list read while messages are being deleted would bring them back for a moment.
            _voicemails.value = rows.filterNot { it.id in deleting }
            _isLoading.value = false
        }
    }

    /** Registers the carrier SMS filter. Safe to call on every screen entry. */
    fun registerSmsFilter() {
        viewModelScope.launch(Dispatchers.IO) {
            voicemailRepo.registerSmsFilter()
        }
    }

    fun syncNow(onResult: (newCount: Int?) -> Unit = {}) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val result = withContext(Dispatchers.IO) { voicemailRepo.syncNow() }
            _isSyncing.value = false
            onResult(result.getOrNull())
            // Awaited, so the status describes this sync and not the last one.
            load()
            // A list that already has messages hides a broken sync, so the
            // failure is announced rather than left to the empty state.
            if (result.isFailure) {
                _syncFailed.value = true
            } else if (result.getOrNull() == 0) {
                _syncFoundNothing.value = true
            }
        }
    }

    private val _carrierSetup = MutableStateFlow<CarrierSetup?>(null)
    val carrierSetup: StateFlow<CarrierSetup?> = _carrierSetup.asStateFlow()

    /**
     * Asks the carrier for the mailbox settings, then follows its answer through to the mailbox:
     * the answer comes back as a hidden SMS, which writes this app's status row, and a mailbox that
     * then answers is the only proof that it all works.
     */
    fun setUpWithCarrier() {
        val current = _carrierSetup.value
        if (current == CarrierSetup.Waiting || current == CarrierSetup.Activating || current == CarrierSetup.Checking) return
        viewModelScope.launch {
            _carrierSetup.value = CarrierSetup.Waiting
            // Listened to before the request goes out, so that a quick answer is not missed.
            val answers = Channel<Unit>(Channel.CONFLATED)
            val listening = launch { statusChanges().collect { answers.trySend(Unit) } }
            try {
                val sent = withContext(Dispatchers.IO) {
                    // The answer only reaches this app through its filter, which the voicemail tab
                    // sets up when opened: from the welcome screen, it may never have been. Its own
                    // request is left out, the one just below asks.
                    voicemailRepo.registerSmsFilter(provisionMissing = false)
                    voicemailRepo.requestProvisioning()
                }.any { it.success }
                if (!sent) {
                    val status = withContext(Dispatchers.IO) { voicemailRepo.getStatus() }
                    _carrierSetup.value = CarrierSetup.Failed(status.takeIf { it in NOTHING_TO_ASK })
                    return@launch
                }
                var timeout = CARRIER_STATUS_TIMEOUT_MS
                var activationAsked = false
                while (true) {
                    if (withTimeoutOrNull(timeout) { answers.receive() } == null) {
                        // An activation under way is left to finish: it says it can take minutes.
                        if (_carrierSetup.value != CarrierSetup.Waiting) return@launch
                        if (activationAsked) {
                            _carrierSetup.value = CarrierSetup.NoAnswer
                            return@launch
                        }
                        // Some carriers stay silent to a status request until the mailbox is asked to
                        // be switched on, as Android's own dialer does from the start.
                        activationAsked = true
                        withContext(Dispatchers.IO) { voicemailRepo.requestActivation() }
                        timeout = CARRIER_ACTIVATION_ANSWER_TIMEOUT_MS
                        continue
                    }
                    when (withContext(Dispatchers.IO) { voicemailRepo.getStatus() }) {
                        VoicemailStatus.ActivationPending -> {
                            _carrierSetup.value = CarrierSetup.Activating
                            timeout = ACTIVATION_TIMEOUT_MS
                        }
                        VoicemailStatus.ServiceRefused -> {
                            _carrierSetup.value = CarrierSetup.Failed(VoicemailStatus.ServiceRefused)
                            return@launch
                        }
                        // The settings are in: whether the mailbox answers decides.
                        VoicemailStatus.Ready,
                        VoicemailStatus.AuthenticationRejected,
                        VoicemailStatus.ServerUnreachable -> {
                            _carrierSetup.value = CarrierSetup.Checking
                            val synced = withContext(Dispatchers.IO) { voicemailRepo.syncNow() }
                            load()
                            _carrierSetup.value =
                                if (synced.isSuccess) CarrierSetup.Working else CarrierSetup.Failed(_status.value)
                            return@launch
                        }
                        // Another change of the status rows, not this answer: keep waiting.
                        else -> Unit
                    }
                }
            } finally {
                listening.cancel()
            }
        }
    }

    /** Each change of this app's voicemail status rows, which the carrier's answer writes. */
    private fun statusChanges() = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        contentResolver.registerContentObserver(VoicemailContract.Status.CONTENT_URI, true, observer)
        awaitClose { contentResolver.unregisterContentObserver(observer) }
    }

    fun togglePlayback(voicemail: Voicemail) {
        if (!voicemail.hasContent) {
            downloadThenPlay(voicemail)
            return
        }
        player.toggle(voicemail.id, ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, voicemail.id))
        if (!voicemail.isRead) {
            markAsRead(voicemail.id, true)
        }
    }

    /**
     * A message listed by another app, the phone's own visual voicemail most often, before its audio
     * is down: that app downloads it when asked, then the row says it has its audio.
     */
    private fun downloadThenPlay(voicemail: Voicemail) {
        if (_downloadingId.value != null) return
        viewModelScope.launch {
            val asked = withContext(Dispatchers.IO) { voicemailRepo.requestContent(voicemail) }
            if (!asked) {
                _message.value = appContext.getString(R.string.voicemail_audio_not_offered)
                return@launch
            }
            _downloadingId.value = voicemail.id
            val downloaded = withTimeoutOrNull(AUDIO_DOWNLOAD_TIMEOUT_MS) {
                _voicemails.mapNotNull { rows -> rows.firstOrNull { it.id == voicemail.id && it.hasContent } }.first()
            }
            Journal.note { "voicemail: the audio asked for ${if (downloaded != null) "arrived" else "never came"}" }
            _downloadingId.value = null
            if (downloaded != null) {
                togglePlayback(downloaded)
            } else {
                _message.value = appContext.getString(R.string.voicemail_audio_download_failed)
            }
        }
    }

    fun seekTo(positionMs: Int) = player.seekTo(positionMs)

    /** Ends playback, for when the list is no longer in front of the user. */
    fun stopPlayback() = player.release()

    fun toggleSpeaker() {
        val enabled = !_isSpeakerOn.value
        _isSpeakerOn.value = enabled
        player.setSpeakerOn(enabled)
    }

    fun markAsRead(id: Long, isRead: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { voicemailRepo.markAsRead(id, isRead) }
            fetchVoicemails()
        }
    }

    /**
     * Takes the messages off the list at once, then deletes them: from the carrier's mailbox first,
     * which goes over the network and can take many seconds. One that could not be deleted comes
     * back, with a message saying so.
     */
    fun delete(ids: Set<Long>) {
        if (_playback.value.playingId in ids) {
            player.release()
        }
        deleting += ids
        _voicemails.update { rows -> rows.filterNot { it.id in ids } }
        viewModelScope.launch {
            val failed = withContext(Dispatchers.IO) { ids.filter { voicemailRepo.delete(it).isFailure } }
            deleting -= ids
            if (failed.isNotEmpty()) _message.value = deleteFailedMessage
            load()
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun consumeAudioUnavailable() {
        _audioUnavailable.value = false
    }

    fun consumeSyncFailed() {
        _syncFailed.value = false
    }

    fun consumeSyncFoundNothing() {
        _syncFoundNothing.value = false
    }
}

/** How long a carrier usually takes to answer a settings request, by hidden SMS. */
private const val CARRIER_STATUS_TIMEOUT_MS = 30_000L

/** How long the answer to a request to switch the mailbox on is waited for. */
private const val CARRIER_ACTIVATION_ANSWER_TIMEOUT_MS = 60_000L

/** How long a carrier switching a mailbox on is waited for, once it said it would. */
private const val ACTIVATION_TIMEOUT_MS = 10 * 60_000L

/** Those where the carrier is not even asked. */
private val NOTHING_TO_ASK = setOf(VoicemailStatus.CarrierUnsupported, VoicemailStatus.CarrierSettingsMissing)

// How long the app a message came from gets to download its audio, over a slow mobile connection.
private const val AUDIO_DOWNLOAD_TIMEOUT_MS = 45_000L

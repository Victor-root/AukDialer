package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.util.decline
import auk.dialer.vroot.controller.util.currentState
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.util.PrivacyMask
import auk.dialer.vroot.controller.util.NumberTagStore
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import auk.dialer.vroot.controller.util.decodeSampledBitmap
import android.net.Uri
import android.provider.BlockedNumberContract
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.VideoProfile
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.callbubble.CallBubble
import auk.dialer.vroot.controller.fakecall.FakeCalls
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.audioState
import auk.dialer.vroot.controller.journal.callKind
import auk.dialer.vroot.controller.journal.callName
import auk.dialer.vroot.controller.journal.callState
import auk.dialer.vroot.controller.journal.contactKind
import auk.dialer.vroot.controller.journal.ending
import auk.dialer.vroot.controller.journal.plainWords
import auk.dialer.vroot.controller.journal.routes
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.controller.util.callerLabel
import auk.dialer.vroot.controller.util.hiddenCallerLabel
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.IncomingRule
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import org.koin.android.ext.android.inject

data class CallSession(
    val call: Call,
    val state: Int,
    val updateTime: Long = System.currentTimeMillis(),
    val connectTimeMillis: Long = 0L
)

/**
 * A call that was forwarded to this phone. [from] holds the numbers it passed through, none when the
 * network only said that the call was forwarded.
 */
data class CallForwarding(val from: List<String>)

class CallService : InCallService() {

    private val contactsRepository: IContactsRepository by inject()
    private val preferenceManager: PreferenceManager by inject()
    private val launcherIconManager: LauncherIconManager by inject()
    private val numberTags: NumberTagStore by inject()
    private val callBubble: CallBubble by inject()
    private val busyRedial: BusyRedial by inject()

    // Read once per binding: the service lives for the calls in progress, and the icon colour
    // only changes from the app's settings.
    private val callScreenComponent by lazy { launcherIconManager.callScreenComponent() }
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private data class CallerKey(val call: Call, val number: String, val account: PhoneAccountHandle?, val presentation: Int)
    private data class CallerInfo(val contact: Contact?, val photo: Bitmap?, val sim: String?, val tag: String?)
    private val callers = NotificationLookup<CallerKey, CallerInfo>(serviceScope)

    private val callStartTimes = mutableMapOf<Call, Long>()
    // Calls that have connected once: resuming one from hold is not a new answer.
    private val connectedCalls = mutableSetOf<Call>()
    // Calls the network flagged as forwarded, with or without the numbers they passed through.
    private val flaggedForwarded = mutableSetOf<Call>()

    // Not told of anywhere: those of contacts set not to ring, and each new one until that is known.
    private val heldBack = mutableSetOf<Call>()

    // Runs while the call screen is being opened for a new call, until it shows or a timeout
    // passes. The ringing notification stays quiet meanwhile rather than peeking over a screen
    // about to cover it, and still alerts should that screen never open.
    private var callScreenStartJob: Job? = null

    // No ringing notification yet while Android 10 takes a moment to tell whether the bubble takes the call.
    private var choosingWhereToRing = false
    private val contactRinger by lazy { ContactRinger(this) }
    private var contactRingerCall: Call? = null
    private val flipToSilence by lazy { FlipToSilence(this, ::silenceRinging) }
    private val proximityRouteSwitcher by lazy {
        ProximityRouteSwitcher(
            this,
            // Not the shared state, which holds the previous call's until Telecom tells about this one.
            audioState = {
                @Suppress("DEPRECATION")
                callAudioState
            },
            setRoute = { setAudioRoute(it) }
        )
    }

    private var startedOnSpeaker = false

    private fun getContactBitmap(photoUri: String?): Bitmap? {
        if (photoUri == null) return null
        return decodeSampledBitmap(contentResolver, Uri.parse(photoUri), NOTIFICATION_PHOTO_SIZE)
    }

    companion object {
        private const val FOLLOWED = "calls"
        // Silent: Telecom already rings and vibrates for an incoming call, and a channel's sound is
        // fixed once created, hence a new id for the old one that played the notification sound.
        private const val CHANNEL_ID = "call_channel_silent"
        private const val LEGACY_CHANNEL_ID = "call_channel"
        private const val NOTIFICATION_PHOTO_SIZE = 256
        private const val NOTIFICATION_ID = 101
        private const val RINGING_NOTIFICATION_ID = 102

        // Before Android 12, a screen an app opens in the 5 seconds after the Home button is held
        // back until they are over. The system itself is not: a quiet notification's full screen
        // intent is opened at once, provided the notification is new, hence an id for ringing calls.
        private val systemOpensCallScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        private const val CALL_SCREEN_START_TIMEOUT_MS = 1500L
        private const val CALLER_CHANGE_DEBOUNCE_MS = 250L
        private const val SCREEN_WAKE_CHECK_MS = 400L
        private const val SCREEN_WAKE_MS = 3000L
        private const val HANG_UP_TIMEOUT_MS = 5000L

        // Android's own names for the network's notice that an incoming call was forwarded: its public
        // API gives the forwarded numbers (Connection.EXTRA_LAST_FORWARDED_NUMBER) but not this notice.
        const val EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION = "android.telephony.event.EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION"
        const val EXTRA_NOTIFICATION_TYPE = "android.telephony.extra.NOTIFICATION_TYPE"
        const val EXTRA_NOTIFICATION_CODE = "android.telephony.extra.NOTIFICATION_CODE"
        const val NOTIFICATION_TYPE_INCOMING_CALL = 1
        const val NOTIFICATION_CODE_FORWARDED_CALL = 0

        private val _currentCallSession = MutableStateFlow<CallSession?>(null)
        val currentCallSession = _currentCallSession.asStateFlow()

        private val _allCalls = MutableStateFlow<List<Call>>(emptyList())
        val allCalls = _allCalls.asStateFlow()

        private val _forwarding = MutableStateFlow<Map<Call, CallForwarding>>(emptyMap())
        val forwarding = _forwarding.asStateFlow()

        private val _preferredCall = MutableStateFlow<Call?>(null)

        private val _audioState = MutableStateFlow<CallAudioState?>(null)
        val audioState = _audioState.asStateFlow()

        val isActivityVisible = MutableStateFlow(false)

        // Not merely out of sight: at the start of a call its screen is about to open.
        private val _callScreenLeft = MutableStateFlow(false)
        val callScreenLeft = _callScreenLeft.asStateFlow()

        // The call ringing in the bubble rather than on the call screen, until it is answered or that screen opens.
        private val _ringingInBubble = MutableStateFlow<Call?>(null)
        val ringingInBubble = _ringingInBubble.asStateFlow()

        // Fires when a call that had connected ends. The call screen cannot tell from the session:
        // once the last call ends there is no session left, not a disconnected one.
        private val _connectedCallEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val connectedCallEnded = _connectedCallEnded.asSharedFlow()

        private var instance: CallService? = null

        fun setPreferredCall(call: Call) {
            Journal.note { "app: ${callName(call)} brought to the call screen" }
            _preferredCall.value = call
            instance?.updateCallState()
        }

        fun mute(muted: Boolean) {
            Journal.note { "app: asks to ${if (muted) "mute" else "unmute"} the microphone" }
            instance?.setMuted(muted)
        }

        fun toggleMute() {
            val currentMute = _audioState.value?.isMuted ?: false
            mute(!currentMute)
        }

        /** The route the audio button switches to from [state]'s, or the same when there is none. */
        @Suppress("DEPRECATION")
        fun nextAudioRoute(state: CallAudioState): Int {
            val supported = state.supportedRouteMask
            val current = state.route
            return when (current) {
                CallAudioState.ROUTE_EARPIECE -> {
                    if ((supported and CallAudioState.ROUTE_BLUETOOTH) != 0) CallAudioState.ROUTE_BLUETOOTH
                    else if ((supported and CallAudioState.ROUTE_SPEAKER) != 0) CallAudioState.ROUTE_SPEAKER
                    else current
                }
                CallAudioState.ROUTE_WIRED_HEADSET -> {
                    if ((supported and CallAudioState.ROUTE_SPEAKER) != 0) CallAudioState.ROUTE_SPEAKER
                    else if ((supported and CallAudioState.ROUTE_BLUETOOTH) != 0) CallAudioState.ROUTE_BLUETOOTH
                    else current
                }
                CallAudioState.ROUTE_BLUETOOTH -> {
                    if ((supported and CallAudioState.ROUTE_SPEAKER) != 0) CallAudioState.ROUTE_SPEAKER
                    else if ((supported and CallAudioState.ROUTE_EARPIECE) != 0) CallAudioState.ROUTE_EARPIECE
                    else current
                }
                CallAudioState.ROUTE_SPEAKER -> {
                    if ((supported and CallAudioState.ROUTE_EARPIECE) != 0) CallAudioState.ROUTE_EARPIECE
                    else if ((supported and CallAudioState.ROUTE_WIRED_HEADSET) != 0) CallAudioState.ROUTE_WIRED_HEADSET
                    else if ((supported and CallAudioState.ROUTE_BLUETOOTH) != 0) CallAudioState.ROUTE_BLUETOOTH
                    else current
                }
                else -> if ((supported and CallAudioState.ROUTE_SPEAKER) != 0) CallAudioState.ROUTE_SPEAKER else current
            }
        }

        /**
         * Still on the CallAudioState route API rather than the CallEndpoint
         * one that replaced it in Android 14. The two describe the audio
         * devices differently, a bitmask against a list of endpoints, so
         * supporting both means carrying both models for the Android 12 and 13
         * devices this app still targets. Worth doing, but as its own change:
         * everything here is on the live-call path.
         */
        @Suppress("DEPRECATION")
        fun setAudioRoute(route: Int) {
            Journal.note { "app: asks for ${routes(route)}, picked by the user" }
            instance?.proximityRouteSwitcher?.onUserRouteChange()
            instance?.setAudioRoute(route)
        }

        @Suppress("DEPRECATION")
        fun cycleAudioRoute() {
            val state = _audioState.value
            if (state == null) {
                Journal.note { "app: audio button without effect, Telecom has not told where the call is heard" }
                return
            }
            val current = state.route
            val nextRoute = nextAudioRoute(state)

            Journal.note { "app: audio button, from ${routes(current)} to ${routes(nextRoute)}" }
            if (nextRoute != current) {
                instance?.proximityRouteSwitcher?.onUserRouteChange()
                instance?.setAudioRoute(nextRoute)
            }
        }

        fun answerCall() {
            val call = _currentCallSession.value?.call
            Journal.note { "app: answers ${call?.let(::callName) ?: "nothing, no call is there"}" }
            call?.answer(VideoProfile.STATE_AUDIO_ONLY)
        }

        fun answerRingingCall(endActive: Boolean) {
            val calls = instance?.ownCalls() ?: return
            val ringing = calls.find { it.currentState == Call.STATE_RINGING }
            if (ringing == null) {
                Journal.note { "app: nothing to answer, no call rings" }
                return
            }
            val others = calls.filter { it != ringing && it.currentState != Call.STATE_DISCONNECTED }

            others.forEach { other ->
                try {
                    Journal.note { "app: ${if (endActive) "ends" else "puts on hold"} ${callName(other)} to answer another" }
                    if (endActive) other.disconnect() else if (other.currentState == Call.STATE_ACTIVE) other.hold()
                } catch (e: Exception) {
                    Journal.failed(e) { "app: making room for another call" }
                }
            }

            try {
                Journal.note { "app: answers ${callName(ringing)}" }
                ringing.answer(VideoProfile.STATE_AUDIO_ONLY)
            } catch (e: Exception) {
                Journal.failed(e) { "app: answering" }
            }
        }

        fun declineCall() {
            val call = _currentCallSession.value?.call
            if (call == null) {
                Journal.note { "app: nothing to decline, no call is there" }
                return
            }
            Journal.note { "app: declines or hangs up ${callName(call)} from the notification" }
            try {
                if (call.currentState == Call.STATE_RINGING) {
                    call.decline()
                } else {
                    call.disconnect()
                }
            } catch (e: Exception) {
                Journal.failed(e) { "app: declining, hangs up instead" }
                try { call.disconnect() } catch (e: Exception) { Journal.failed(e) { "app: hanging up" } }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Journal.note { "call service: started" }
        Journal.follow(FOLLOWED, true)
        callBubble.watch()
        serviceScope.launch {
            isActivityVisible.collect { visible ->
                Journal.note { "call screen: ${if (visible) "in sight" else "out of sight"}" }
                if (visible) {
                    callScreenStartJob?.cancel()
                    callScreenStartJob = null
                    _ringingInBubble.value = null
                }
                _callScreenLeft.value = !visible && callScreenStartJob == null
                _currentCallSession.value?.call?.let { currentCall ->
                    updateNotification(currentCall)
                }
            }
        }
        serviceScope.launch {
            _ringingInBubble.collectLatest { if (it != null) openCallScreenOnceLocked(it) }
        }
        // The caller can be saved, tagged or renamed during the call.
        serviceScope.launch {
            merge(contactsRepository.changes, numberTags.tags.filterNotNull().drop(1), preferenceManager.settingsChanged.drop(1))
                .collectLatest {
                    delay(CALLER_CHANGE_DEBOUNCE_MS)
                    callers.outdate()
                    _currentCallSession.value?.call?.let { updateNotification(it) }
                }
        }
        // Starting the service in the foreground with the microphone type is what lets the app keep
        // capturing once the call screen is left: without it, Android hands it silence.
        serviceScope.launch {
            combine(CallRecorder.isStarting, CallRecorder.isRecording) { starting, recording -> starting || recording }
                .distinctUntilChanged()
                .collect { _currentCallSession.value?.call?.let { updateNotification(it) } }
        }
    }

    private val callCallback = object : Call.Callback() {
        override fun onDetailsChanged(call: Call, details: Call.Details) {
            super.onDetailsChanged(call, details)
            Journal.note { "${callName(call)}: details now ${callKind(this@CallService, preferenceManager, call)}" }
            updateForwarding(call)
            if (_currentCallSession.value?.call === call && displayedCaller != null &&
                callerKey(call) != displayedCaller
            ) updateNotification(call)
        }

        override fun onConnectionEvent(call: Call, event: String?, extras: Bundle?) {
            super.onConnectionEvent(call, event, extras)
            // The names of what comes along, not what it holds.
            Journal.note { "${callName(call)}: network event ${plainWords(event?.substringAfterLast('.').orEmpty())}, with ${plainWords(extras?.keySet().orEmpty().joinToString(" ") { it.substringAfterLast('.') })}" }
            if (event == EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION &&
                extras?.getInt(EXTRA_NOTIFICATION_TYPE, -1) == NOTIFICATION_TYPE_INCOMING_CALL &&
                extras.getInt(EXTRA_NOTIFICATION_CODE, -1) == NOTIFICATION_CODE_FORWARDED_CALL
            ) {
                flaggedForwarded.add(call)
                updateForwarding(call)
            }
        }

        override fun onStateChanged(call: Call, state: Int) {
            super.onStateChanged(call, state)
            Journal.note {
                "${callName(call)}: now ${callState(state)}" +
                    if (state == Call.STATE_DISCONNECTED) ", ${ending(call.details.disconnectCause)}" else ""
            }
            updateCallState()
            if (state != Call.STATE_RINGING) {
                if (call == contactRingerCall) stopContactRinger()
                _ringingInBubble.compareAndSet(call, null)
            }
            
            if (state == Call.STATE_ACTIVE && connectedCalls.add(call)) {
                busyRedial.reset()
                if (!FakeCalls.isFakeCall(this@CallService, call.details)) startAutoRecordingIfEnabled(call)
            }

            if (state == Call.STATE_DISCONNECTED) {
                val cause = call.details.disconnectCause
                handleDisconnect(call, cause)

                val remaining = ownCalls().filter { it.currentState != Call.STATE_DISCONNECTED }
                if (remaining.isEmpty()) {
                    removeForeground()
                    cancelNotification()
                } else {
                    _currentCallSession.value?.call?.let { updateNotification(it) }
                }
            } else {
                _currentCallSession.value?.call?.let { updateNotification(it) }
            }
        }
    }

    /** "SIM 1" or "SIM 2", on a phone with more than one SIM. */
    private fun simLabelFor(call: Call): String? =
        SimBadges.forCall(this, preferenceManager, call.details)?.let { SimBadges.label(this, it) }

    private fun updateForwarding(call: Call) {
        val numbers = call.details.extras?.getStringArrayList(Connection.EXTRA_LAST_FORWARDED_NUMBER).orEmpty()
        val forwarded = numbers.isNotEmpty() || call in flaggedForwarded
        if (forwarded) Journal.note { "${callName(call)}: forwarded, through ${numbers.size} numbers, flagged by the network ${call in flaggedForwarded}" }
        _forwarding.update { if (forwarded) it + (call to CallForwarding(numbers)) else it - call }
    }

    private fun startAutoRecordingIfEnabled(call: Call) {
        if (!preferenceManager.getBoolean(PreferenceManager.KEY_CALL_RECORDING, false)) return
        if (!preferenceManager.getBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, false)) return
        if (CallRecorder.isRecording.value) {
            Journal.note { "recording: not started by itself, one is already under way" }
            return
        }

        val number = call.details.handle?.schemeSpecificPart ?: ""
        serviceScope.launch(Dispatchers.IO) {
            val name = if (number.isNotEmpty()) {
                try {
                    contactsRepository.getContactByNumber(number)?.name
                } catch (e: Exception) {
                    Journal.failed(e) { "recording: finding the contact" }
                    null
                } ?: number
            } else {
                hiddenCallerLabel(this@CallService, call.details) ?: number
            }
            Journal.note { "recording: starts by itself" }
            CallRecorder.start(this@CallService, name)
        }
    }

    /** A number that is no contact, followed by its tag when it has one. */
    private fun withNumberTag(shownNumber: String, number: String, privacy: PrivacyMask): String =
        runCatching { numberTags.find(number)?.label }.noted { "call notification" }.getOrNull()
            ?.let { "$shownNumber · ${privacy.text(it)}" }
            ?: shownNumber

    private fun handleDisconnect(call: Call, cause: DisconnectCause?) {
        val number = call.details.handle?.schemeSpecificPart ?: ""
        if (call.details.connectTimeMillis != 0L) _connectedCallEnded.tryEmit(Unit)

        // Also cancels a recording still starting: it would otherwise carry on after the call.
        if (ownCalls().none { it != call && it.currentState == Call.STATE_ACTIVE }) {
            CallRecorder.stop(this)
        }

        if (cause?.code == DisconnectCause.BUSY) busyRedial.onBusy(number, call.details.accountHandle)

        val wasNeverConnected = call.details.connectTimeMillis == 0L
        val isIncoming = call.details.callDirection == Call.Details.DIRECTION_INCOMING
        val isOutgoing = call.details.callDirection == Call.Details.DIRECTION_OUTGOING

        if (isOutgoing && wasNeverConnected) {
            val failMessage = when {
                auk.dialer.vroot.controller.util.isAirplaneModeOn(this) &&
                    cause?.code != DisconnectCause.LOCAL && cause?.code != DisconnectCause.CANCELED ->
                    getString(R.string.call_failed_airplane_mode)
                cause?.code == DisconnectCause.RESTRICTED ->
                    getString(R.string.call_failed_restricted)
                cause?.code == DisconnectCause.ERROR ->
                    cause.description?.toString()?.takeIf { it.isNotBlank() } ?: getString(R.string.call_failed_generic)
                else -> null
            }
            if (failMessage != null) {
                serviceScope.launch(Dispatchers.Main) {
                    android.widget.Toast.makeText(applicationContext, failMessage, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        
        if (isIncoming && wasNeverConnected && (cause?.code == DisconnectCause.MISSED || cause?.code == DisconnectCause.REMOTE)) {
            if (!isNumberBlocked(number) || preferenceManager.getInt(PreferenceManager.KEY_BLOCK_LOG_VISIBILITY, 0) == 1) {
                showMissedCallNotification(call)
            } else {
                Journal.note { "missed call: not notified, from a blocked number" }
            }
        } else if (isIncoming && wasNeverConnected) {
            Journal.note { "missed call: not one, ${ending(cause)}" }
        }
    }

    /**
     * Telecom rings with the ringtone the contacts database gives it, which misses two cases: a
     * contact set to no ringtone (an empty ringtone gets a fallback ring) and a private contact,
     * unknown to the system. For those the app silences Telecom and rings itself.
     */
    private fun ringForContact(call: Call, number: String) {
        if (number.isEmpty()) {
            Journal.note { "ringing: left to the phone, the caller has no number" }
            return
        }
        serviceScope.launch {
            val contact = withContext(Dispatchers.IO) {
                try {
                    contactsRepository.getContactByNumber(number)
                } catch (e: Exception) {
                    Journal.failed(e) { "ringing: finding the contact" }
                    null
                }
            }
            Journal.note { "ringing: ${callName(call)} is from ${contactKind(contact)}" }
            if (contact == null) return@launch
            val ringtone = contact.customRingtone
            val ringsItself = ringtone == "" || (contact.id.startsWith("p") && !ringtone.isNullOrEmpty())
            if (!ringsItself || call.currentState != Call.STATE_RINGING) {
                Journal.note { "ringing: left to the phone" }
                return@launch
            }
            Journal.note { "ringing: by the app in place of the phone, ${if (ringtone.isNullOrEmpty()) "no ringtone" else "the contact's ringtone"}" }
            contactRingerCall = call
            contactRinger.start(ringtone.orEmpty())
        }
    }

    /** Telecom leaves a self-managed line to ring by itself. */
    private fun ringForFakeCall(call: Call, number: String) {
        serviceScope.launch {
            val contact = withContext(Dispatchers.IO) {
                number.takeIf { it.isNotEmpty() }?.let { runCatching { contactsRepository.getContactByNumber(it) }.noted { "call notification" }.getOrNull() }
            }
            if (call.currentState != Call.STATE_RINGING) return@launch
            contactRingerCall = call
            contactRinger.start(contact?.customRingtone ?: Settings.System.DEFAULT_RINGTONE_URI.toString())
        }
    }

    private fun stopContactRinger() {
        contactRingerCall = null
        contactRinger.stop()
    }

    // Listens for the flip only while a call rings and the option is on.
    private fun updateFlipToSilence(calls: List<Call>) {
        val ringing = calls.any { it.currentState == Call.STATE_RINGING }
        if (ringing && preferenceManager.getBoolean(PreferenceManager.KEY_FLIP_TO_SILENCE, false)) {
            flipToSilence.start()
        } else {
            flipToSilence.stop()
        }
    }

    private fun isLive(calls: List<Call>) =
        calls.any { it.currentState == Call.STATE_ACTIVE || it.currentState == Call.STATE_DIALING }

    // Listens to the proximity sensor only while a call is live and the option is on.
    private fun updateAutoSpeaker(calls: List<Call>) {
        val autoSpeaker = preferenceManager.autoSpeaker
        val followsEar = autoSpeaker == PreferenceManager.AUTO_SPEAKER_ONCE_ON || autoSpeaker == PreferenceManager.AUTO_SPEAKER_FROM_START
        if (followsEar && isLive(calls)) {
            proximityRouteSwitcher.start(speakerFirst = autoSpeaker == PreferenceManager.AUTO_SPEAKER_FROM_START)
        } else {
            proximityRouteSwitcher.stop()
        }
        startOnSpeaker(calls)
        if (calls.isEmpty()) {
            proximityRouteSwitcher.onCallsEnded()
            startedOnSpeaker = false
        }
    }

    // Once until every call has ended, and never away from a headset.
    @Suppress("DEPRECATION")
    private fun startOnSpeaker(calls: List<Call>) {
        if (startedOnSpeaker || preferenceManager.autoSpeaker != PreferenceManager.AUTO_SPEAKER_AT_START_ONLY || !isLive(calls)) return
        val state = callAudioState ?: return
        startedOnSpeaker = true
        if (state.route != CallAudioState.ROUTE_EARPIECE || state.supportedRouteMask and CallAudioState.ROUTE_SPEAKER == 0) return
        Journal.note { "speaker: the call starts on it" }
        setAudioRoute(CallAudioState.ROUTE_SPEAKER)
    }

    // Same as a volume key press: Telecom stops its ringer, and the app's own ringer follows.
    private fun silenceRinging() {
        Journal.note { "ringing: silenced by turning the phone over" }
        silenceTelecomRinger(this)
        if (contactRingerCall != null) stopContactRinger()
    }

    // Volume or power key while ringing: Telecom asks the in-call app to go quiet too.
    override fun onSilenceRinger() {
        super.onSilenceRinger()
        val echo = contactRingerCall != null && contactRinger.isOwnSilenceEcho()
        Journal.note { "ringing: the phone goes silent, ${if (echo) "as the app itself asked" else "after a volume or power key most likely"}" }
        if (contactRingerCall != null && !echo) stopContactRinger()
    }

    private fun isNumberBlocked(number: String): Boolean {
        if (number.isEmpty()) return false
        return try {
            BlockedNumberContract.isBlocked(this, number)
        } catch (e: Exception) {
            Journal.failed(e) { "app: asking whether the number is blocked" }
            false
        }
    }

    // Android's block list stops a blocked call before it gets here; one that still arrives is
    // turned down the same way, and told about like those.
    private fun handleBlockedCall(call: Call, number: String) {
        call.decline()
        if (preferenceManager.getBoolean(PreferenceManager.KEY_BLOCK_NOTIFICATION, true)) {
            BlockedCallNotifier.notify(this, number, call.details.handlePresentation, PrivacyMask.of(this, preferenceManager))
        }
    }

    private fun showMissedCallNotification(call: Call) {
        if (!preferenceManager.getBoolean(PreferenceManager.KEY_MISSED_CALL_NOTIFICATIONS, true)) {
            Journal.note { "missed call: not notified, the setting is off" }
            return
        }

        val handle = call.details.handle
        val number = handle?.schemeSpecificPart ?: ""

        val contact = if (number.isNotEmpty()) {
            try {
                contactsRepository.getContactByNumber(number)
            } catch (e: Exception) {
                Journal.failed(e) { "missed call: finding the contact" }
                null
            }
        } else null
        Journal.note { "missed call: notified, from ${contactKind(contact)}" }

        val privacy = PrivacyMask.of(this, preferenceManager)
        val contactName = contact?.name?.let { privacy.name(it) }
            ?: hiddenCallerLabel(this, call.details)
            ?: withNumberTag(privacy.number(number), number, privacy)
        val contactPhoto = getContactBitmap(privacy.photo(contact?.photoUri))

        // Which SIM took the call only means something when there is more than one.
        val simLabel = simLabelFor(call)

        MissedCallNotifier.notify(this, number, contactName, contactPhoto, simLabel)
    }

    /**
     * INCLUDE_SELF_MANAGED_CALLS, needed for the app's own lines (the fake calls' and the debug one),
     * also hands over every other app's self-managed calls, WhatsApp's or Signal's: those are left to
     * the app they belong to.
     */
    private fun isOtherApps(call: Call): Boolean =
        call.details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED) && !FakeCalls.isFakeCall(this, call.details) &&
            call.details.accountHandle?.componentName != ComponentName(this, DebugCallConnectionService::class.java)

    private fun ownCalls(): List<Call> = getCalls().orEmpty().filterNot { isOtherApps(it) || it in heldBack }

    private fun updateCallState() {
        val calls = ownCalls()
        _allCalls.value = calls
        updateFlipToSilence(calls)
        updateAutoSpeaker(calls)

        calls.forEach { c ->
            if (c.currentState == Call.STATE_ACTIVE) {
                val detailsTime = c.details.connectTimeMillis
                if (detailsTime > 0) {
                    callStartTimes[c] = detailsTime
                } else if (!callStartTimes.containsKey(c)) {
                    callStartTimes[c] = System.currentTimeMillis()
                }
            }
        }
        callStartTimes.keys.retainAll(calls.toSet())

        val preferred = _preferredCall.value
        if (preferred != null && (preferred !in calls || preferred.currentState == Call.STATE_DISCONNECTED)) {
            _preferredCall.value = null
        }

        val activePreferred = if (preferred != null && preferred.currentState != Call.STATE_DISCONNECTED && preferred.currentState != Call.STATE_HOLDING) preferred else null

        val priorityCall = calls.find { it.currentState == Call.STATE_RINGING }
            ?: activePreferred
            ?: calls.find { it.currentState == Call.STATE_DIALING || it.currentState == Call.STATE_CONNECTING }
            ?: calls.find { it.currentState == Call.STATE_ACTIVE }
            ?: calls.find { it == preferred }
            ?: calls.find { it.currentState == Call.STATE_HOLDING }
            ?: calls.firstOrNull { it.currentState != Call.STATE_DISCONNECTED }

        if (priorityCall != null && priorityCall != _currentCallSession.value?.call) {
            Journal.note { "call screen: about ${callName(priorityCall)}, of ${calls.size}" }
        }
        if (priorityCall != null) {
            val connectTime = callStartTimes[priorityCall] ?: 0L
            _currentCallSession.value = CallSession(priorityCall, priorityCall.currentState, connectTimeMillis = connectTime)
        } else {
            _currentCallSession.value = null
        }
    }

    private fun removeForeground() {
        callers.clear()
        displayedCaller = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        Journal.note { "${callName(call)}: added, ${callKind(this, preferenceManager, call)}" }

        val isFakeCall = FakeCalls.isFakeCall(this, call.details)
        if (isOtherApps(call)) {
            Journal.note { "${callName(call)}: left to the app it belongs to" }
            return
        }

        instance = this
        call.registerCallback(callCallback)
        updateForwarding(call)

        val number = call.details.handle?.schemeSpecificPart ?: ""
        busyRedial.onCallAdded(number)
        // Only incoming calls are screened: one the user places to a blocked number is theirs to make.
        // A ringing call is incoming even when Telecom hands it over with no direction, as it does for
        // a call it learns of without the usual notice (seen right after airplane mode was left).
        val isIncoming = call.details.callDirection == Call.Details.DIRECTION_INCOMING ||
            call.currentState == Call.STATE_RINGING
        if (isIncoming && !isFakeCall && isNumberBlocked(number)) {
            Journal.note { "${callName(call)}: from a blocked number, declined" }
            handleBlockedCall(call, number)
            return
        }

        if (isIncoming && !isFakeCall && call.currentState == Call.STATE_RINGING && preferenceManager.hasIncomingRules()) {
            heldBack.add(call)
            serviceScope.launch {
                val rule = withContext(Dispatchers.IO) {
                    runCatching { contactsRepository.getIncomingRuleOf(number) }.noted { "app: finding what this contact's calls become" }.getOrNull()
                }
                if (rule == null || rule == IncomingRule.Ring) {
                    heldBack.remove(call)
                    if (call.currentState != Call.STATE_DISCONNECTED) takeCall(call, number, isFakeCall, isIncoming)
                } else if (call.currentState == Call.STATE_RINGING) {
                    turnAway(call, rule)
                }
            }
            return
        }
        takeCall(call, number, isFakeCall, isIncoming)
    }

    /**
     * Turns away a call from a contact set not to ring, out of sight: no screen, no notification. It
     * is answered only with no other call there, which Android would put on hold for it.
     */
    private fun turnAway(call: Call, rule: IncomingRule) {
        silenceTelecomRinger(this)
        call.unregisterCallback(callCallback)
        val isAlone = getCalls().orEmpty().all { it == call || it.currentState == Call.STATE_DISCONNECTED }
        if (rule != IncomingRule.HangUp || !isAlone) {
            Journal.note { "${callName(call)}: declined, as set for this contact" }
            call.decline()
            return
        }
        Journal.note { "${callName(call)}: answered to be hung up at once, as set for this contact" }
        setMuted(true)
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                Journal.note { "${callName(call)}: now ${callState(state)}" }
                if (state == Call.STATE_ACTIVE) call.disconnect()
            }
        })
        call.answer(VideoProfile.STATE_AUDIO_ONLY)
        serviceScope.launch {
            delay(HANG_UP_TIMEOUT_MS)
            if (call in heldBack && call.currentState != Call.STATE_DISCONNECTED) {
                Journal.note { "${callName(call)}: not connected in time, hung up all the same" }
                call.disconnect()
            }
        }
    }

    private fun takeCall(call: Call, number: String, isFakeCall: Boolean, isIncoming: Boolean) {
        if (isIncoming && call.currentState == Call.STATE_RINGING && (getCalls()?.size ?: 1) == 1) {
            if (isFakeCall) ringForFakeCall(call, number) else ringForContact(call, number)
        } else if (call.currentState == Call.STATE_RINGING) {
            Journal.note { "ringing: left to the phone, another call is there" }
        }

        updateCallState()
        if (call.currentState != Call.STATE_RINGING || isActivityVisible.value) {
            openCallScreen(call)
            if (call.currentState == Call.STATE_RINGING) wakeScreenIfAsleep(call)
            return
        }
        // At once, but on Android 10, which takes a moment to tell whether an app fills the screen.
        serviceScope.launch(start = CoroutineStart.UNDISPATCHED) {
            choosingWhereToRing = true
            val inBubble = try { callBubble.takesIncomingCall() } finally { choosingWhereToRing = false }
            if (call.currentState == Call.STATE_DISCONNECTED) return@launch
            if (inBubble) {
                Journal.note { "${callName(call)}: an app fills the screen, rings in the bubble" }
                _ringingInBubble.value = call
                _callScreenLeft.value = true
                updateNotification(call)
            } else {
                openCallScreen(call)
                wakeScreenIfAsleep(call)
            }
        }
    }

    /**
     * The call screen lights the screen as it opens. Some phones (Honor, over the always-on display)
     * open it and stay asleep all the same: the call then rang unseen.
     */
    private fun wakeScreenIfAsleep(call: Call) {
        val power = getSystemService(PowerManager::class.java)
        if (power.isInteractive) return
        serviceScope.launch {
            delay(SCREEN_WAKE_CHECK_MS)
            if (power.isInteractive || call.currentState != Call.STATE_RINGING) return@launch
            Journal.note { "call screen: the phone is still asleep, waking it" }
            // The flag for an activity to do it, FLAG_TURN_SCREEN_ON, is the very one left unheeded.
            @Suppress("DEPRECATION")
            power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "AukDialer::IncomingCall")
                .acquire(SCREEN_WAKE_MS)
        }
    }

    private fun openCallScreen(call: Call) {
        if (!isActivityVisible.value) {
            callScreenStartJob?.cancel()
            _callScreenLeft.value = false
            callScreenStartJob = serviceScope.launch {
                delay(CALL_SCREEN_START_TIMEOUT_MS)
                callScreenStartJob = null
                if (!isActivityVisible.value) {
                    _callScreenLeft.value = true
                    Journal.note { "call screen: not shown in time, the notification alerts" }
                    _currentCallSession.value?.call?.let { updateNotification(it) }
                }
            }
        }
        updateNotification(call)

        val intent = Intent().setComponent(callScreenComponent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            startActivity(intent)
            Journal.note { "call screen: asked for" }
        } catch (e: Exception) {
            Journal.failed(e) { "call screen: opening it" }
            callScreenStartJob?.cancel()
            callScreenStartJob = null
            updateNotification(call)
        }
    }

    /** The bubble does not show over the lock screen: a phone woken up there gets the call screen instead. */
    private suspend fun openCallScreenOnceLocked(call: Call) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        callbackFlow {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    trySend(Unit)
                }
            }
            registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_ON))
            awaitClose { unregisterReceiver(receiver) }
        }.first { keyguard.isKeyguardLocked }
        _ringingInBubble.value = null
        openCallScreen(call)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        Journal.note { "${callName(call)}: removed, ${getCalls()?.size ?: 0} left" }
        call.unregisterCallback(callCallback)
        if (call == contactRingerCall) stopContactRinger()
        _ringingInBubble.compareAndSet(call, null)
        connectedCalls.remove(call)
        flaggedForwarded.remove(call)
        _forwarding.update { it - call }
        // The microphone is the user's again, unless in a conversation: how it is there is their own doing.
        if (heldBack.remove(call) && ownCalls().isEmpty()) setMuted(false)
        updateCallState()
        if (ownCalls().isEmpty()) {
            CallRecorder.stop(this)
            removeForeground()
            cancelNotification()
        } else {
            _currentCallSession.value?.call?.let { updateNotification(it) }
        }
    }

    // OVERRIDE_DEPRECATION as well: the framework method this overrides is
    // itself deprecated, and the compiler asks about the override separately.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        Journal.note { "audio: ${audioState(audioState)}" }
        _audioState.value = audioState
        proximityRouteSwitcher.onAudioStateChange()
        startOnSpeaker(ownCalls())
        _currentCallSession.value?.call?.let { updateNotification(it) }
    }


    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.action?.let { Journal.note { "call notification: $it" } }
        when (intent?.action) {
            "ANSWER_CALL" -> {
                val inBubble = _ringingInBubble.value != null
                answerCall()
                if (!inBubble && !isActivityVisible.value) {
                    val activityIntent = Intent().setComponent(callScreenComponent).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    }
                    startActivity(activityIntent)
                }
            }
            "DECLINE_CALL" -> declineCall()
            "TOGGLE_MUTE" -> toggleMute()
            "TOGGLE_SPEAKER" -> cycleAudioRoute()
        }
        // Each notification action also starts the service. Finish this request and let
        // Telecom's binding keep the service alive while a call is in progress.
        stopSelf(startId)
        return START_NOT_STICKY
    }

    private var displayedCaller: CallerKey? = null

    private fun callerKey(call: Call): CallerKey {
        val details = call.details
        return CallerKey(call, details.handle?.schemeSpecificPart.orEmpty(), details.accountHandle, details.handlePresentation)
    }

    private fun loadCaller(key: CallerKey, details: Call.Details): CallerInfo {
        val contact = key.number.takeIf { it.isNotEmpty() }?.let {
            runCatching { contactsRepository.getContactByNumber(it) }
                .noted { "call notification: finding the contact" }.getOrNull()
        }
        val photo = runCatching {
            val privacy = PrivacyMask.of(this, preferenceManager)
            getContactBitmap(privacy.photo(contact?.photoUri))
        }.noted { "call notification: loading the photo" }.getOrNull()
        val sim = runCatching {
            SimBadges.forCall(this, preferenceManager, details)?.let { SimBadges.label(this, it) }
        }.noted { "call notification: identifying the SIM" }.getOrNull()
        val tag = if (contact == null && key.number.isNotEmpty()) {
            runCatching { numberTags.find(key.number)?.label }.noted { "call notification" }.getOrNull()
        } else null
        return CallerInfo(contact, photo, sim, tag)
    }

    private fun updateNotification(call: Call) {
        val isRinging = call.currentState == Call.STATE_RINGING
        if (call.currentState == Call.STATE_DISCONNECTED || (isRinging && choosingWhereToRing)) return
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_calls),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(channel)
        notificationManager.deleteNotificationChannel(LEGACY_CHANNEL_ID)

        // Keep the immediate display state independent of contact and photo lookups.
        val key = callerKey(call)
        displayedCaller = key
        val details = call.details
        val number = key.number
        val info = callers.getOrLoad(key, { loadCaller(key, details) }) {
            if (_currentCallSession.value?.call === call && callerKey(call) == key) {
                updateNotification(call)
            }
        }
        val privacy = PrivacyMask.of(this, preferenceManager)
        val contact = info?.contact
        val contactName = contact?.let { privacy.name(it.name) } ?: callerLabel(this, details)
            ?: (privacy.number(number) + (info?.tag?.let { " · " + privacy.text(it) } ?: ""))
        val contactPhoto = info?.photo?.takeUnless { privacy.enabled }
        val simLabel = info?.sim
        
        val fullScreenIntent = Intent().setComponent(callScreenComponent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            if (isRinging) call.hashCode() else 0,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(this, CallService::class.java).apply { action = "ANSWER_CALL" }
        val answerPendingIntent = PendingIntent.getService(this, 1, answerIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val declineIntent = Intent(this, CallService::class.java).apply { action = "DECLINE_CALL" }
        val declinePendingIntent = PendingIntent.getService(this, 2, declineIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val speakerIntent = Intent(this, CallService::class.java).apply { action = "TOGGLE_SPEAKER" }
        val speakerPendingIntent = PendingIntent.getService(this, 4, speakerIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val personBuilder = androidx.core.app.Person.Builder()
            .setName(contactName)
            .setImportant(true)
        // The caller's number lets Do Not Disturb match the call to a starred contact it lets
        // through: without it the call's notification, full screen included, was held back.
        if (number.isNotEmpty()) personBuilder.setUri("tel:$number")
        
        if (contactPhoto != null) {
            personBuilder.setIcon(IconCompat.createWithBitmap(contactPhoto))
        }
        val person = personBuilder.build()

        val audioState = _audioState.value
        val audioRoute = audioState?.route ?: CallAudioState.ROUTE_EARPIECE
        val audioLabel = when (audioRoute) {
            CallAudioState.ROUTE_SPEAKER -> getString(R.string.audio_route_speaker)
            CallAudioState.ROUTE_BLUETOOTH -> {
                try {
                    audioState?.activeBluetoothDevice?.name ?: getString(R.string.audio_route_bluetooth)
                } catch (e: SecurityException) {
                    getString(R.string.audio_route_bluetooth)
                }
            }
            CallAudioState.ROUTE_WIRED_HEADSET -> getString(R.string.audio_route_headset)
            else -> getString(R.string.audio_route_handset)
        }

        val contentText = buildString {
            if (isRinging) append(getString(R.string.call_status_incoming)) else append(getString(R.string.notif_active_call))
            if (!simLabel.isNullOrEmpty()) {
                append(" ")
                append(getString(R.string.notif_via_sim, simLabel))
            }
        }

        // Over the call screen or the bubble, a heads-up would only repeat it. It alerts while the
        // call is on neither, nor about to be.
        val alerts = isRinging && !isActivityVisible.value && callScreenStartJob == null &&
            _ringingInBubble.value == null
        val opensCallScreen = systemOpensCallScreen && callScreenStartJob != null
        Journal.note {
            "call notification: for ${callName(call)}, from ${contactKind(contact)}, " +
                (if (isRinging) "ringing, " else "") + if (alerts) "alerts over the screen" else "quiet"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(if (isRinging) R.drawable.ic_notification_incoming_call else R.drawable.ic_call_ongoing)
            .setContentTitle(contactName)
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(fullScreenPendingIntent)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(false)
            .setSilent(!alerts)
            .setOnlyAlertOnce(!isRinging)
            // Read by Do Not Disturb, which does not look at the call style's own person.
            .addPerson(person)
            .setStyle(
                if (isRinging) {
                    NotificationCompat.CallStyle.forIncomingCall(person, declinePendingIntent, answerPendingIntent)
                } else {
                    NotificationCompat.CallStyle.forOngoingCall(person, declinePendingIntent)
                }
            )

        if (isRinging) {
            builder.setColor(getColor(R.color.notification_incoming_call))
            if (alerts || opensCallScreen) builder.setFullScreenIntent(fullScreenPendingIntent, true)
        } else {
            // The call's running time rather than when the notification was last posted.
            callStartTimes[call]?.let { startedAt ->
                builder.setWhen(startedAt).setShowWhen(true).setUsesChronometer(true)
            }
            builder.addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.stat_sys_speakerphone,
                    audioLabel,
                    speakerPendingIntent
                ).build()
            )
        }

        val notification = builder.build()
        val id = if (isRinging && systemOpensCallScreen) RINGING_NOTIFICATION_ID else NOTIFICATION_ID
        val phoneCall = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        if (CallRecorder.usesMicrophone() && CallRecorder.hasPermission(this)) {
            // Android grants the microphone type only while the app is in sight, as when the user
            // taps record on the call screen; a recording started out of sight goes on without it.
            try {
                startForeground(id, notification, phoneCall or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                return
            } catch (e: SecurityException) {
                Journal.failed(e) { "call notification: keeping the microphone in the background" }
            }
        }
        startForeground(id, notification, phoneCall)
    }

    private fun cancelNotification() {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
        notificationManager.cancel(RINGING_NOTIFICATION_ID)
    }

    override fun onDestroy() {
        super.onDestroy()
        Journal.note { "call service: ended" }
        Journal.follow(FOLLOWED, false)
        flipToSilence.stop()
        proximityRouteSwitcher.stop()
        CallRecorder.stop(this)
        if (instance == this) instance = null
        _ringingInBubble.value = null
        serviceScope.cancel()
    }
}

package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.util.currentState
import auk.dialer.vroot.controller.journal.contactKind
import auk.dialer.vroot.controller.journal.callName
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.view.components.runAnimationsOnSteadyClock
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import auk.dialer.vroot.controller.util.AukHaptics
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.callerLabel
import androidx.compose.ui.graphics.luminance
import auk.dialer.vroot.view.theme.LocalAccentBarColor
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.view.screen.ExpressiveCallScreen
import auk.dialer.vroot.view.theme.AukTheme
import auk.dialer.vroot.view.theme.AukStaticMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import auk.dialer.vroot.modal.db.NumberTagEntity

private data class CallIdentity(
    val number: String,
    val name: String,
    val photoUri: String?,
    val backgroundUri: String?,
    val company: String? = null,
    val tag: NumberTagEntity? = null
)

private data class CachedCallIdentity(
    val identity: CallIdentity,
    val version: Int
)

class CallActivity : ComponentActivity() {

    private val contactsRepo: IContactsRepository by inject()
    private val preferenceManager: PreferenceManager by inject()
    private val numberTags: auk.dialer.vroot.controller.util.NumberTagStore by inject()
    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var isFinishingCall = false
    private var inFrontSince = Long.MAX_VALUE
    private val identityCache = mutableMapOf<String, CachedCallIdentity>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        CallBackgroundStore.attach(preferenceManager)

        if (CallService.allCalls.value.none { it.currentState != Call.STATE_DISCONNECTED } &&
            CallService.currentCallSession.value == null
        ) {
            Journal.note { "call screen: opened with no call left, closes" }
            // A late tap on a notification: leave as a finished call does, without lighting the screen.
            dismissCallScreen()
            return
        }

        turnScreenOnAndShowWhileLocked()

        if (preferenceManager.getBoolean(PreferenceManager.KEY_KEEP_SCREEN_ON, true)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        setupProximitySensor()
        applySystemBarStyle(isNightMode())

        // A ringing screen sent to the back is no longer recomposing. Finish its task even
        // when the caller hangs up while the user is still in another app.
        lifecycleScope.launch {
            CallService.currentCallSession.collectLatest { session ->
                if (session == null || session.state == Call.STATE_DISCONNECTED) {
                    delay(1200)
                    dismissCallScreen()
                }
            }
        }

        runAnimationsOnSteadyClock()
        setContent {
            // The call screen paints its own full bleed background and drives the system bars from
            // applySystemBarStyle, so it opts out of the app wide accent bars.
            AukTheme(systemBars = false) {
                val session by CallService.currentCallSession.collectAsState()
                val audioState by CallService.audioState.collectAsState()
                val settingsState by preferenceManager.settingsChanged.collectAsState()

                var retainedSession by remember { mutableStateOf<CallSession?>(null) }
                LaunchedEffect(session) {
                    session?.let { retainedSession = it }
                }

                val displaySession = session ?: retainedSession
                val displayCall = displaySession?.call
                val callState = session?.state

                // Left for as long as the call lasts, not closed: a call answered from the notification
                // finds its screen again, and Android's recent apps keep no card of a screen gone.
                // The keypad and dialogs still consume Back before this handler.
                BackHandler(enabled = callState != null && callState != Call.STATE_DISCONNECTED) {
                    if (!moveTaskToBack(false)) finish()
                }

                val identity = if (displayCall != null) {
                    rememberCallIdentity(displayCall, settingsState)
                } else {
                    null
                }

                // A photo or custom background sits under a scrim of the theme's surface at the top,
                // so the status bar always lies on that surface: its icons follow the theme alone.
                // Except the gradient style, which puts the accent itself under the bar when no image
                // is set for the call.
                val backgroundStyle = remember(settingsState) {
                    preferenceManager.getInt(
                        PreferenceManager.KEY_CALL_BACKGROUND_STYLE,
                        PreferenceManager.CALL_BACKGROUND_ANIMATED
                    )
                }
                val accentUnderBar = backgroundStyle == PreferenceManager.CALL_BACKGROUND_GRADIENT &&
                    identity?.backgroundUri == null
                val lightSystemBarIcons = if (accentUnderBar) {
                    LocalAccentBarColor.current.luminance() < 0.5f
                } else {
                    isSystemInDarkTheme()
                }

                DisposableEffect(lightSystemBarIcons) {
                    applySystemBarStyle(lightSystemBarIcons)
                    onDispose { }
                }

                LaunchedEffect(Unit) {
                    CallService.connectedCallEnded.collect {
                        if (preferenceManager.getBoolean(PreferenceManager.KEY_VIBRATE_ON_HANGUP, false)) {
                            AukHaptics.play(this@CallActivity, AukHaptics.Vibration.Hangup, preferenceManager)
                        }
                    }
                }

                // Only held against the ear: on speaker, Bluetooth or a headset the screen has to
                // stay usable whatever comes near it.
                val audioRoute = audioState?.route
                LaunchedEffect(callState, audioRoute, settingsState) {
                    val inCall = callState == Call.STATE_ACTIVE || callState == Call.STATE_DIALING
                    val atEar = audioRoute == null || audioRoute == CallAudioState.ROUTE_EARPIECE
                    if (inCall && atEar) acquireProximityLock() else releaseProximityLock()
                }

                LaunchedEffect(callState, settingsState) {
                    val keepScreenOn =
                        preferenceManager.getBoolean(PreferenceManager.KEY_KEEP_SCREEN_ON, true)
                    if (keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    if (callState == Call.STATE_ACTIVE &&
                        preferenceManager.getBoolean(PreferenceManager.KEY_VIBRATE_ON_ANSWER, true)
                    ) {
                        AukHaptics.play(this@CallActivity, AukHaptics.Vibration.Answer, preferenceManager)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    AnimatedContent(
                        targetState = displayCall,
                        transitionSpec = {
                            fadeIn(animationSpec = AukStaticMotion.screenEnterEffects())
                                .togetherWith(
                                    fadeOut(animationSpec = AukStaticMotion.screenExitEffects())
                                )
                        },
                        label = "CallSwitch"
                    ) { targetCall ->
                        if (targetCall == null) {
                            Box(modifier = Modifier.fillMaxSize())
                        } else {
                            val isDisplayed = targetCall === displayCall
                            val targetIdentity =
                                if (isDisplayed && identity != null) {
                                    identity
                                } else {
                                    rememberCallIdentity(targetCall, settingsState)
                                }
                            val targetState = if (isDisplayed) {
                                session?.state ?: targetCall.currentState
                            } else {
                                targetCall.currentState
                            }
                            val connectTime = if (isDisplayed) {
                                displaySession.connectTimeMillis
                            } else {
                                targetCall.details.connectTimeMillis
                            }

                            ExpressiveCallScreen(
                                call = targetCall,
                                callState = targetState,
                                contactName = targetIdentity.name,
                                phoneNumber = targetIdentity.number,
                                photoUri = targetIdentity.photoUri,
                                company = targetIdentity.company,
                                tag = targetIdentity.tag,
                                audioState = audioState,
                                initialConnectTime = connectTime,
                                backgroundUri = targetIdentity.backgroundUri
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun rememberCallIdentity(call: Call, settingsState: Int): CallIdentity {
        val context = LocalContext.current
        val number = remember(call) { call.details?.handle?.schemeSpecificPart.orEmpty() }
        // A withheld, unknown or payphone caller is named as such, a fake one as the user chose, not by a number Telecom may still pass.
        val hiddenLabel = remember(call) { callerLabel(context, call.details) }

        var identity by remember(number, hiddenLabel) {
            val base = cachedIdentity(number, settingsState)
                ?: CallIdentity(number, hiddenLabel ?: number, null, null)
            mutableStateOf(
                if (base.backgroundUri == null) {
                    base.copy(backgroundUri = CallBackgroundStore.defaultModel(context))
                } else {
                    base
                }
            )
        }

        LaunchedEffect(number, settingsState) {
            val handle = number.ifEmpty { null }

            // Its picture would tell who a hidden contact is.
            val isHidden = handle != null && withContext(Dispatchers.IO) { runCatching { contactsRepo.isHiddenContact(handle) }.noted { "call screen" }.getOrDefault(false) }
            val handleResult = CallBackgroundStore.resolveResult(context, handle.takeUnless { isHidden }, null)
            val handleBackground = handleResult.uri
            if (handleBackground != null && handleBackground != identity.backgroundUri) {
                identity = identity.copy(backgroundUri = handleBackground)
            }

            val lookup = if (handle == null) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    runCatching { contactsRepo.getContactByNumber(number) }.noted { "call screen" }
                }
            }
            val contact = lookup?.getOrNull()
            val contactFailed = lookup?.isFailure == true

            val contactId = contact?.id?.takeIf { it.isNotBlank() }
            val idResult = if (handleBackground == null && contactId != null) {
                CallBackgroundStore.resolveResult(context, handle, contactId)
            } else {
                null
            }

            val resolvedBackground = handleBackground ?: idResult?.uri
            val resolveFailed =
                handleResult.failed || idResult?.failed == true || contactFailed
            val defaultBackground = CallBackgroundStore.defaultModelAsync(context)
            val background = resolvedBackground
                ?: identity.backgroundUri.takeIf { resolveFailed }
                ?: defaultBackground

            val resolved = CallIdentity(
                number = number,
                name = contact?.name?.takeIf { it.isNotBlank() }
                    ?: identity.name.takeIf { contactFailed && it.isNotBlank() }
                    ?: hiddenLabel ?: number,
                photoUri = contact?.photoUri ?: identity.photoUri.takeIf { contactFailed },
                backgroundUri = background,
                company = contact?.company ?: identity.company.takeIf { contactFailed },
                tag = if (contact == null && !contactFailed && handle != null) {
                    withContext(Dispatchers.IO) { numberTags.find(number) }
                } else {
                    identity.tag.takeIf { contactFailed }
                }
            )
            Journal.note {
                "call screen: ${callName(call)} is from ${contactKind(contact)}, picture " + when {
                    resolvedBackground != null -> "of its own"
                    background == null -> "none"
                    resolveFailed -> "kept, reading its own failed"
                    else -> "the default one"
                } + if (resolved.tag != null) ", with a tag" else ""
            }
            cacheIdentity(number, resolved, settingsState)
            identity = resolved
        }

        return identity
    }

    private fun cachedIdentity(number: String, version: Int): CallIdentity? {
        if (number.isEmpty()) return null
        val cached = identityCache[number] ?: return null
        if (cached.version != version) return null
        return cached.identity
    }

    private fun cacheIdentity(number: String, identity: CallIdentity, version: Int) {
        identityCache.entries.removeAll { it.value.version != version }
        if (number.isEmpty()) return
        identityCache[number] = CachedCallIdentity(identity, version)
    }

    private fun isNightMode(): Boolean {
        return (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }

    private fun applySystemBarStyle(lightIcons: Boolean) {
        val style = if (lightIcons) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private fun setupProximitySensor() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        if (powerManager.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximityWakeLock = powerManager.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "AukDialer::ProximityWakeLock"
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseProximityLock()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!isFinishingCall && CallService.allCalls.value.any { it.currentState != Call.STATE_DISCONNECTED }) {
            turnScreenOnAndShowWhileLocked()
        }
    }

    private fun dismissCallScreen() {
        if (isFinishingCall || isFinishing || isDestroyed) return
        isFinishingCall = true

        if (CallService.allCalls.value.any { it.currentState != Call.STATE_DISCONNECTED }) {
            isFinishingCall = false
            return
        }

        Journal.note { "call screen: closes, no call left" }
        setShowWhenLocked(false)
        setTurnScreenOn(false)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        finishAndRemoveTask()
    }

    private fun turnScreenOnAndShowWhileLocked() {
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON)
    }

    override fun onStart() {
        super.onStart()
        CallService.isActivityVisible.value = true
    }

    override fun onStop() {
        super.onStop()
        CallService.isActivityVisible.value = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) inFrontSince = SystemClock.uptimeMillis()
    }

    /** The event answers the call, or is a part of a press that will: Android is not to change the volume with it. */
    private fun answersWith(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP ||
            !preferenceManager.getBoolean(PreferenceManager.KEY_ANSWER_WITH_VOLUME_UP, false)
        ) return false
        // During another call the button is for its volume.
        val call = CallService.allCalls.value.singleOrNull { it.currentState != Call.STATE_DISCONNECTED }
        if (call?.currentState != Call.STATE_RINGING) return false
        // Android mostly keeps the press, to silence the ringing, and only lets the release through. One
        // begun before the screen was there was not meant for the call.
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && event.downTime >= inFrontSince) {
            Journal.note { "call screen: volume up pressed" }
            CallService.answerCall()
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = answersWith(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = answersWith(event) || super.onKeyUp(keyCode, event)

    private fun acquireProximityLock() {
        if (preferenceManager.getBoolean(PreferenceManager.KEY_PROXIMITY_SENSOR, true)) {
            proximityWakeLock?.let {
                if (it.isHeld) return
                it.acquire()
                Journal.note { "call screen: the phone may turn the screen off at the ear" }
            }
        }
    }

    private fun releaseProximityLock() {
        proximityWakeLock?.let {
            if (!it.isHeld) return
            it.release()
            Journal.note { "call screen: the screen stays on at the ear" }
        }
    }
}

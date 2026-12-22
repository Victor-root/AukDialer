package auk.dialer.vroot.view.screen

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.media.AudioManager
import android.media.ToneGenerator
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import android.util.Log
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.automirrored.outlined.PhoneForwarded
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.controller.util.callerLabel
import auk.dialer.vroot.controller.util.hiddenCallerLabel
import auk.dialer.vroot.view.components.FittedText
import androidx.compose.ui.graphics.Shape
import auk.dialer.vroot.view.components.GlassNeutralAlpha
import auk.dialer.vroot.view.components.glass
import auk.dialer.vroot.view.components.glassContainerColor
import auk.dialer.vroot.view.components.glassOr
import com.kyant.backdrop.Backdrop
import auk.dialer.vroot.view.components.LocalGlassBackdrop
import auk.dialer.vroot.view.components.rememberGlassPage
import auk.dialer.vroot.view.components.SimBadgeWithName
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.LocalPrivacyMask
import coil.compose.AsyncImage
import auk.dialer.vroot.controller.CallRecorder
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.DebugCallTrace
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.view.components.AukSelectionDialog
import auk.dialer.vroot.view.components.ContactCompany
import auk.dialer.vroot.view.components.NumberTagText
import auk.dialer.vroot.view.components.rememberTagTones
import auk.dialer.vroot.modal.db.NumberTagEntity
import auk.dialer.vroot.view.theme.callColors
import auk.dialer.vroot.view.theme.aukAvatarShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.util.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

@Composable
fun ExpressiveCallScreen(
    call: Call,
    callState: Int,
    contactName: String,
    phoneNumber: String,
    photoUri: String?,
    audioState: CallAudioState?,
    initialConnectTime: Long = 0L,
    backgroundUri: String? = null,
    company: String? = null,
    tag: NumberTagEntity? = null
) {
    val view = LocalView.current
    val context = LocalContext.current
    // Nothing may be able to send a text (no SMS app), and the call screen must not go down for it.
    // A task of its own: the call screen removes its task when the call ends, and would take the
    // message being written with it.
    // A withheld, unknown or payphone caller has no number to text back.
    val canMessageCaller = remember(call) { hiddenCallerLabel(context, call.details) == null }
    fun openMessageToCaller() {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_SENDTO)
                    .setData(Uri.parse("smsto:$phoneNumber"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    if (BuildConfig.DEBUG_TOOLS) {
        val insetsDensity = LocalDensity.current
        val statusBarTopPx = WindowInsets.statusBars.getTop(insetsDensity)
        val cutoutTopPx = WindowInsets.displayCutout.getTop(insetsDensity)
        val systemBarsTopPx = WindowInsets.systemBars.getTop(insetsDensity)
        LaunchedEffect(statusBarTopPx, cutoutTopPx, systemBarsTopPx) {
            Log.d(
                "AukCallDebug",
                "insets: statusBarTop=${statusBarTopPx}px cutoutTop=${cutoutTopPx}px systemBarsTop=${systemBarsTopPx}px density=${insetsDensity.density}"
            )
        }
    }

    val preferenceManager = koinInject<PreferenceManager>()
    val contactsRepo = koinInject<IContactsRepository>()

    val recordingLabel = contactName.ifBlank { phoneNumber }
    // An unknown caller is named by their number: both read in the familiar national form.
    val privacy = LocalPrivacyMask.current
    val shownNumber = remember(phoneNumber, privacy) { privacy.number(phoneNumber) }
    val shownName = if (contactName == phoneNumber) shownNumber else privacy.name(contactName)
    val shownPhoto = privacy.photo(photoUri)
    val microphoneDeniedText = stringResource(R.string.call_recording_microphone_denied)
    // Asked when recording is tapped without the microphone and without Shizuku to capture instead.
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            CallRecorder.start(context, recordingLabel)
        } else {
            Toast.makeText(context, microphoneDeniedText, Toast.LENGTH_LONG).show()
        }
    }
    
    val allCalls by CallService.allCalls.collectAsState()
    val otherCall = remember(allCalls, call) {
        @Suppress("DEPRECATION")
        allCalls.find { it != call && it.state != Call.STATE_DISCONNECTED }
    }

    // Which SIM, on a phone with more than one.
    val sim = remember(call) { SimBadges.forCall(context, preferenceManager, call.details) }
    val showSimName = remember { preferenceManager.getBoolean(PreferenceManager.KEY_SIM_SHOW_NAME, false) }
    // A forwarded call says where it was forwarded from, by name when that number is a contact.
    val forwarding = CallService.forwarding.collectAsState().value[call]
    val forwardedNumber = forwarding?.from?.lastOrNull()
    var forwardedFrom by remember(forwardedNumber, privacy) { mutableStateOf(forwardedNumber?.let { privacy.number(it) }) }
    LaunchedEffect(forwardedNumber, privacy) {
        if (forwardedNumber != null) {
            val contact = try { contactsRepo.getContactByNumber(forwardedNumber) } catch (_: Exception) { null }
            if (contact != null) forwardedFrom = privacy.name(contact.name)
        }
    }
    val forwardedText = when {
        forwarding == null -> null
        forwardedFrom != null -> stringResource(R.string.call_forwarded_from, forwardedFrom!!)
        else -> stringResource(R.string.call_forwarded)
    }
    val isMuted = audioState?.isMuted ?: false

    var callDuration by remember(initialConnectTime) {
        mutableLongStateOf(
            if (initialConnectTime > 0) (System.currentTimeMillis() - initialConnectTime) / 1000 else 0L
        )
    }
    var showKeypad by remember { mutableStateOf(false) }
    var showAudioPicker by remember { mutableStateOf(false) }
    var typedDigits by remember { mutableStateOf("") }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val settingsState by preferenceManager.settingsChanged.collectAsState()
    val showCallScreenAvatar = remember(settingsState) {
        preferenceManager.getBoolean(PreferenceManager.KEY_SHOW_CALL_SCREEN_AVATAR, true)
    }
    
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val shortScreen = isShortCallScreen(configuration)

    LaunchedEffect(callState, call.details.connectTimeMillis, initialConnectTime) {
        if (callState == Call.STATE_ACTIVE) {
            val connectTime = when {
                initialConnectTime > 0 -> initialConnectTime
                call.details.connectTimeMillis > 0 -> call.details.connectTimeMillis
                else -> System.currentTimeMillis()
            }
            while (true) {
                callDuration = (System.currentTimeMillis() - connectTime) / 1000
                delay(1.seconds)
            }
        }
    }

    BackHandler(showKeypad) {
        showKeypad = false
    }

    if (showAudioPicker) {
        val earIcon = ImageVector.vectorResource(id = R.drawable.ic_ear)
        val supported = audioState?.supportedRouteMask ?: 0
        val handsetLabel = stringResource(R.string.audio_route_handset)
        val speakerLabel = stringResource(R.string.audio_route_speaker)
        val headsetLabel = stringResource(R.string.audio_route_headset)
        val bluetoothLabel = stringResource(R.string.audio_route_bluetooth)
        val options = remember(supported, handsetLabel, speakerLabel, headsetLabel, bluetoothLabel) {
            mutableListOf<Pair<String, Int>>().apply {
                if ((supported and CallAudioState.ROUTE_EARPIECE) != 0) add(handsetLabel to CallAudioState.ROUTE_EARPIECE)
                if ((supported and CallAudioState.ROUTE_SPEAKER) != 0) add(speakerLabel to CallAudioState.ROUTE_SPEAKER)
                if ((supported and CallAudioState.ROUTE_WIRED_HEADSET) != 0) add(headsetLabel to CallAudioState.ROUTE_WIRED_HEADSET)
                if ((supported and CallAudioState.ROUTE_BLUETOOTH) != 0) {
                    val deviceName = try {
                        audioState?.activeBluetoothDevice?.name
                    } catch (e: SecurityException) {
                        null
                    }
                    add((deviceName ?: bluetoothLabel) to CallAudioState.ROUTE_BLUETOOTH)
                }
            }
        }

        AukSelectionDialog<Pair<String, Int>>(
            onDismissRequest = { showAudioPicker = false },
            title = stringResource(R.string.audio_output_title),
            items = options,
            itemLabel = { option -> option.first },
            onItemSelected = { option ->
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                CallService.setAudioRoute(option.second)
            },
            isSelected = { option -> option.second == audioState?.route },
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            itemIcon = { option ->
                when (option.second) {
                    CallAudioState.ROUTE_SPEAKER -> Icons.AutoMirrored.Filled.VolumeUp
                    CallAudioState.ROUTE_BLUETOOTH -> Icons.Default.Bluetooth
                    CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Default.Headset
                    else -> earIcon
                }
            }
        )
    }

    val backgroundStyle = remember(settingsState) {
        preferenceManager.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, PreferenceManager.CALL_BACKGROUND_ANIMATED)
    }
    val callButtonOrder = remember(settingsState) { preferenceManager.getCallButtonOrder() }
    val callButtonsShowAction = remember(settingsState) { preferenceManager.callButtonsShowAction() }
    val recordingEnabled = remember(settingsState) {
        preferenceManager.getBoolean(PreferenceManager.KEY_CALL_RECORDING, false)
    }
    val isRecording by CallRecorder.isRecording.collectAsState()

    // Once the call is over there is nothing left to answer, decline, mute or hold: showing any of
    // those rows for the last beat before the screen closes reads as the call having connected.
    val callHasEnded = callState == Call.STATE_DISCONNECTED || callState == Call.STATE_DISCONNECTING

    val statusText = callStatusText(callState, callDuration)

    val hasBluetooth = ((audioState?.supportedRouteMask ?: 0) and CallAudioState.ROUTE_BLUETOOTH) != 0

    val otherCallCard: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = otherCall != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            otherCall?.let { oc ->
                var ocName by remember(oc, privacy) {
                    mutableStateOf(
                        callerLabel(context, oc.details)
                            ?: privacy.number(oc.details.handle?.schemeSpecificPart.orEmpty())
                    )
                }
                LaunchedEffect(oc) {
                    val number = oc.details.handle?.schemeSpecificPart ?: ""
                    if (number.isNotEmpty()) {
                        val contact = try { contactsRepo.getContactByNumber(number) } catch (_: Exception) { null }
                        if (contact != null) ocName = privacy.name(contact.name)
                    }
                }

                // The other call is not always the one on hold: while a second call rings, the first
                // is still under way. Only a held call can be swapped back in.
                val ocState = oc.details.state
                val ocIsHeld = ocState == Call.STATE_HOLDING
                val canSwap = ocIsHeld && callState != Call.STATE_RINGING
                val swapToOtherCall: () -> Unit = {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    try {
                        CallService.setPreferredCall(oc)
                        if (call.details.state != Call.STATE_HOLDING) {
                            call.hold()
                        }
                        oc.unhold()
                    } catch (e: Exception) {
                        try { oc.unhold() } catch (e2: Exception) {}
                    }
                }
                val ocStatus = when (ocState) {
                    Call.STATE_HOLDING -> stringResource(R.string.call_status_on_hold)
                    Call.STATE_ACTIVE -> stringResource(R.string.call_status_active)
                    Call.STATE_RINGING -> stringResource(R.string.call_status_incoming)
                    Call.STATE_DIALING, Call.STATE_CONNECTING -> stringResource(R.string.call_status_calling)
                    else -> ""
                }
                Surface(
                    enabled = canSwap,
                    onClick = swapToOtherCall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                if (ocIsHeld) Icons.Default.PauseCircle else Icons.Default.Call,
                                contentDescription = null,
                                tint = readableOn(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                // A name goes on a second line, then
                                // ends in an ellipsis; a number, which does not break well, shrinks to be
                                // read whole.
                                val isNumber = ocName.all { it.isDigit() || it in "+()-.*# " }
                                FittedText(
                                    text = ocName,
                                    style = MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.onSurface),
                                    minFontSize = OtherCallNameMinFontSize,
                                    maxLines = if (isNumber) 1 else 2,
                                    wholeText = isNumber
                                )
                                Text(
                                    text = ocStatus,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = readableOn(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceVariant)
                                )
                            }
                        }
                        IconButton(onClick = { oc.disconnect() }) {
                            Icon(Icons.Default.CallEnd, contentDescription = stringResource(R.string.action_end), tint = MaterialTheme.callColors.decline)
                        }
                    }
                }
            }
        }
    }

    // The status bubble also says what the call is: forwarded, in the theme's colour (a round badge
    // with an arrow ahead of the text, and the word after the status), and which SIM, at its end.
    // With the keypad open there is no room for either.
    val statusPill: @Composable (Boolean) -> Unit = { showDetails ->
        val forwarded = forwardedText.takeIf { showDetails }
        val pillSim = sim.takeIf { showDetails }
        val textColor = when (callState) {
            Call.STATE_ACTIVE -> MaterialTheme.colorScheme.onPrimaryContainer
            Call.STATE_HOLDING -> MaterialTheme.callColors.onHoldContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        // On the filled bubbles the theme's colour would melt into them.
        val forwardedColor = if (callState == Call.STATE_RINGING || callState == Call.STATE_DIALING) {
            readableOn(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceContainerHighest)
        } else {
            textColor
        }
        Surface(
            color = when (callState) {
                Call.STATE_ACTIVE -> MaterialTheme.colorScheme.primaryContainer
                Call.STATE_HOLDING -> MaterialTheme.callColors.holdContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
            },
            // Round ends on one line; on several, round corners that keep clear of the text.
            shape = RoundedCornerShape(StatusPillCorner)
        ) {
            StatusPillContent(
                modifier = Modifier.padding(
                    start = if (forwarded != null) 4.dp else 18.dp,
                    end = 18.dp,
                    top = if (forwarded != null) 4.dp else 8.dp,
                    bottom = if (forwarded != null) 4.dp else 8.dp
                ),
                status = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (forwarded != null) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.PhoneForwarded,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            text = buildAnnotatedString {
                                append(statusText)
                                if (forwarded != null) {
                                    if (statusText.isNotEmpty()) append(" · ")
                                    withStyle(SpanStyle(color = forwardedColor, fontWeight = FontWeight.ExtraBold)) {
                                        append(forwarded)
                                    }
                                }
                            },
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = textColor,
                            textAlign = TextAlign.Center
                        )
                    }
                },
                sim = pillSim?.let {
                    {
                        SimBadgeWithName(
                            sim = it,
                            showName = showSimName,
                            textStyle = MaterialTheme.typography.labelLarge,
                            height = 20.dp,
                            textColor = textColor
                        )
                    }
                }
            )
        }
    }

    val heroSection: @Composable () -> Unit = {
        if (showKeypad) {
            // The keypad and the full button grid already fill most of the screen below this, so
            // the avatar, phone number, recording and SIM chips are dropped: at full size they used
            // to push the name past the top of the screen and get clipped there.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                FittedText(
                    text = shownName,
                    style = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
                    minFontSize = MaterialTheme.typography.labelLarge.fontSize,
                    maxLines = 2,
                    preferredLines = 1,
                    modifier = if (BuildConfig.DEBUG_TOOLS) {
                        Modifier.onGloballyPositioned {
                            Log.d("AukCallDebug", "compactNameText: y=${it.positionInRoot().y} height=${it.size.height}")
                        }
                    } else Modifier
                )
                Spacer(modifier = Modifier.height(8.dp))
                statusPill(false)
            }
        } else {
            // The avatar gives up room, down to a smaller size, before the details run into the
            // buttons below: a forwarded call and a SIM make them taller.
            HeroFittingAvatar(
                fullAvatarSize = heroAvatarSize(isLandscape),
                avatar = {
                    AnimatedVisibility(
                        visible = showCallScreenAvatar,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (callState == Call.STATE_RINGING || callState == Call.STATE_DIALING) {
                                PulsingAvatar(shownPhoto, isLandscape)
                            } else {
                                HeroAvatar(shownPhoto, isLandscape)
                            }
                            Spacer(modifier = Modifier.height(if (isLandscape) 12.dp else 20.dp))
                        }
                    }
                },
                details = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // A long name shrinks to be read whole before it is cut.
                        val nameStyle = if (isLandscape) MaterialTheme.typography.headlineMediumEmphasized else MaterialTheme.typography.displaySmallEmphasized
                        FittedText(
                            text = shownName,
                            style = nameStyle.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
                            minFontSize = MaterialTheme.typography.headlineSmall.fontSize,
                            maxLines = 3,
                            preferredLines = 2
                        )

                        if (!company.isNullOrBlank()) {
                            ContactCompany(
                                company = company,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }

                        if (tag != null) {
                            val tagColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                            NumberTagText(
                                tag = tag.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = tagColor,
                                modifier = Modifier.padding(top = 6.dp),
                                iconColor = rememberTagTones(tag.color)?.text ?: tagColor
                            )
                        }

                        if (phoneNumber.isNotEmpty() && phoneNumber != contactName) {
                            Text(
                                text = shownNumber,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        statusPill(true)

                        if (isRecording) {
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.FiberManualRecord,
                                    contentDescription = null,
                                    tint = MaterialTheme.callColors.decline,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.call_recording_in_progress),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.callColors.decline
                                )
                            }
                        }
                    }
                }
            )
        }
    }

    val keypadSection: @Composable (Boolean) -> Unit = { compact ->
        InCallKeypad(
            typedDigits = typedDigits,
            compact = compact,
            onDigitDown = { digit ->
                typedDigits += digit
                try { call.playDtmfTone(digit) } catch (e: Exception) {}
            },
            onDigitUp = { try { call.stopDtmfTone() } catch (e: Exception) {} },
            onBackspace = { typedDigits = typedDigits.dropLast(1) }
        )
    }

    val activeControls: @Composable (Boolean) -> Unit = { compact ->
        ActiveCallControls(
            callState = callState,
            isMuted = isMuted,
            audioState = audioState,
            showKeypad = showKeypad,
            recordingEnabled = recordingEnabled,
            isRecording = isRecording,
            compact = compact,
            onToggleMute = { CallService.mute(!isMuted) },
            onToggleKeypad = { showKeypad = !showKeypad },
            onAudioClick = {
                if (hasBluetooth) showAudioPicker = true else CallService.cycleAudioRoute()
            },
            // Telecom holds this call itself once the second one is placed: holding it here left it
            // on hold whenever the user came back without dialing. The dialer opens in the app's own
            // task, the call screen keeping a task of its own.
            onAddCall = {
                try {
                    context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {}
            },
            onToggleHold = {
                try {
                    if (callState == Call.STATE_HOLDING) call.unhold() else call.hold()
                } catch (e: Exception) {}
            },
            canMessage = canMessageCaller,
            onMessage = { openMessageToCaller() },
            onToggleRecording = {
                when {
                    isRecording -> CallRecorder.stop()
                    CallRecorder.canStart(context) -> CallRecorder.start(context, recordingLabel)
                    else -> microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onEndCall = {
                DebugCallTrace.add("app: hang up button")
                try { call.disconnect() } catch (e: Exception) {}
            },
            order = callButtonOrder,
            showAction = callButtonsShowAction,
            audioActionRoute = audioState?.takeIf { !hasBluetooth }?.let(CallService::nextAudioRoute)
        )
    }

    val incomingControls: @Composable (Boolean) -> Unit = { compact ->
        val useCustomUI = preferenceManager.getInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, 0)
        val onDeclineCallAction = {
            DebugCallTrace.add("app: decline button")
            try {
                if (call.details.state == Call.STATE_RINGING) {
                    call.reject(Call.REJECT_REASON_DECLINED)
                } else {
                    call.disconnect()
                }
            } catch (e: Exception) {
                try { call.disconnect() } catch (e: Exception) {}
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 24.dp)
        ) {
            if (otherCall != null) {
                CallWaitingButtons(
                    onAnswerHold = {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        CallService.answerRingingCall(endActive = false)
                    },
                    onEndAndAnswer = {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        CallService.answerRingingCall(endActive = true)
                    },
                    onDecline = {
                        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                        onDeclineCallAction()
                    }
                )
            } else {
                // The iOS style carries its own message button.
                if (useCustomUI != 2 && canMessageCaller) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallActionButton(
                            icon = Icons.AutoMirrored.Filled.Message,
                            isActive = false,
                            label = stringResource(R.string.action_message),
                            compact = compact,
                            modifier = Modifier.width(if (compact) 108.dp else 132.dp)
                        ) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onDeclineCallAction()
                            openMessageToCaller()
                        }
                    }
                }

                when (useCustomUI) {
                    1 -> IncomingCallButtons(
                        onAnswer = { try { call.answer(VideoProfile.STATE_AUDIO_ONLY) } catch (e: Exception) {} },
                        onDecline = onDeclineCallAction
                    )
                    2 -> IPhoneSwipeToAnswer(
                        onAnswer = { try { call.answer(VideoProfile.STATE_AUDIO_ONLY) } catch (e: Exception) {} },
                        onDecline = onDeclineCallAction,
                        onMessage = if (canMessageCaller) {
                            {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                onDeclineCallAction()
                                openMessageToCaller()
                            }
                        } else {
                            null
                        }
                    )
                    3 -> VerticalSwipeToAnswer(
                        onAnswer = { try { call.answer(VideoProfile.STATE_AUDIO_ONLY) } catch (e: Exception) {} },
                        onDecline = onDeclineCallAction
                    )
                    else -> HorizontalSwipeToAnswer(
                        onAnswer = { try { call.answer(VideoProfile.STATE_AUDIO_ONLY) } catch (e: Exception) {} },
                        onDecline = onDeclineCallAction
                    )
                }
            }
        }
    }

    val glassCall = rememberGlassPage()
    CompositionLocalProvider(LocalGlassBackdrop provides glassCall.backdrop) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            ExpressiveBackground(shownPhoto, privacy.photo(backgroundUri), backgroundStyle, glassCall.contentModifier)

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        otherCallCard()
                        heroSection()
                        // Under the caller rather than in place of the controls: those keep the hang up
                        // button, and the button that closes the keypad again.
                        if (showKeypad && !callHasEnded) {
                            Spacer(modifier = Modifier.height(8.dp))
                            keypadSection(true)
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        when {
                            callHasEnded -> {}
                            callState == Call.STATE_RINGING -> incomingControls(true)
                            else -> activeControls(true)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .then(
                            if (BuildConfig.DEBUG_TOOLS) {
                                Modifier.onGloballyPositioned {
                                    Log.d("AukCallDebug", "outerColumn: y=${it.positionInRoot().y} height=${it.size.height} width=${it.size.width}")
                                }
                            } else Modifier
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    otherCallCard()

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        // Centering can push the header above the top of this box once the keypad and
                        // the button grid leave it too little room; anchoring to the top when the keypad
                        // is open sends any overflow down into the keypad instead of behind the status bar.
                        verticalArrangement = if (showKeypad) Arrangement.Top else Arrangement.Center,
                        // With the keypad open, the header takes only its own height, and the keypad
                        // the rest, its keys sized to it.
                        modifier = (if (showKeypad) Modifier else Modifier.weight(1f))
                            .then(
                                if (BuildConfig.DEBUG_TOOLS) {
                                    Modifier.onGloballyPositioned {
                                        Log.d("AukCallDebug", "heroBox: y=${it.positionInRoot().y} height=${it.size.height} showKeypad=$showKeypad")
                                    }
                                } else Modifier
                            )
                    ) {
                        heroSection()
                    }

                    if (showKeypad && !callHasEnded) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 16.dp), contentAlignment = Alignment.Center) {
                            keypadSection(shortScreen)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        when {
                            callHasEnded -> {}
                            callState == Call.STATE_RINGING -> incomingControls(shortScreen)
                            else -> activeControls(shortScreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PulsingAvatar(photoUri: String?, isLandscape: Boolean = false) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alpha"
    )

    val avatarSize = heroAvatarSize(isLandscape)

    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(avatarSize * 0.9f)
                .scale(scale)
                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = alpha), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(avatarSize * 1.1f)
                .scale(scale * 1.2f)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = alpha * 0.5f), CircleShape)
        )
        HeroAvatar(photoUri, isLandscape)
    }
}

@Composable
fun FloatingParticles() {
    val infiniteTransition = rememberInfiniteTransition(label = "particles")

    Box(modifier = Modifier.fillMaxSize()) {
        repeat(10) { index ->
            val startX = (index * 100f) % 1000f
            val startY = (index * 150f) % 1500f

            val animX by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 100f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 10000 + index * 1000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "x_$index"
            )

            val animY by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = -150f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 12000 + index * 1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "y_$index"
            )

            val alpha by infiniteTransition.animateFloat(
                initialValue = 0.1f,
                targetValue = 0.4f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 8000, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "alpha_$index"
            )

            Box(
                modifier = Modifier
                    .offset(x = (startX + animX).dp, y = (startY + animY).dp)
                    .size((10 + index % 20).dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha))
                    .blur(2.dp)
            )
        }
    }
}

/**
 * A call screen too short for the full size controls: a small phone, or large text. The controls,
 * keypad and avatar then take their compact sizes, or the timer and the hang up button get crushed.
 */
private fun isShortCallScreen(configuration: Configuration): Boolean =
    configuration.screenHeightDp / configuration.fontScale < 720f

/** The size [HeroFittingAvatar] gives the avatar, where it had to be smaller than the full one. */
private val LocalHeroAvatarSize = compositionLocalOf<Dp?> { null }

@Composable
private fun heroAvatarSize(isLandscape: Boolean): Dp {
    LocalHeroAvatarSize.current?.let { return it }
    val configuration = LocalConfiguration.current
    val share = if (isShortCallScreen(configuration)) 0.15f else 0.22f
    return if (isLandscape) 120.dp
           else (configuration.screenHeightDp.dp * share).coerceAtMost(200.dp)
}

@Composable
fun HeroAvatar(photoUri: String?, isLandscape: Boolean = false) {
    val prefs = koinInject<PreferenceManager>()
    val shapeVal = prefs.getInt(PreferenceManager.KEY_AVATAR_SHAPE, 0)
    val avatarShape = aukAvatarShape(shapeVal)

    val size = heroAvatarSize(isLandscape)
    val iconSize = size * 0.6f

    Box(
        modifier = Modifier
            .size(size)
            .clip(avatarShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        if (!photoUri.isNullOrEmpty()) {
            AsyncImage(
                model = photoUri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().clip(avatarShape),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                Icons.Default.Person,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

/** What the call is doing, or its running time once connected. */
@Composable
fun callStatusText(callState: Int, seconds: Long): String = when (callState) {
    Call.STATE_DISCONNECTED -> stringResource(R.string.call_status_ended)
    Call.STATE_HOLDING -> stringResource(R.string.call_status_on_hold)
    Call.STATE_ACTIVE -> formatDuration(seconds)
    Call.STATE_DIALING -> stringResource(R.string.call_status_calling)
    Call.STATE_RINGING -> stringResource(R.string.call_status_incoming)
    Call.STATE_CONNECTING -> stringResource(R.string.call_status_connecting)
    else -> ""
}

fun formatDuration(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", m, s)
}

/**
 * [color], brought towards the text colour of [background] until it reads on it: a theme colour made
 * to fill buttons can be too dark on a dark surface, or too light on a light one.
 */
private fun readableOn(color: Color, background: Color, minContrast: Double = 4.5): Color {
    val bg = background.copy(alpha = 1f)
    val towards = if (bg.luminance() < 0.5f) Color.White else Color.Black
    var step = 0
    var candidate = color
    while (step < 10 && ColorUtils.calculateContrast(candidate.toArgb(), bg.toArgb()) < minContrast) {
        step++
        candidate = lerp(color, towards, step / 10f)
    }
    return candidate
}

/**
 * The answer or decline colour for a swipe hint. Those colours are made to fill buttons and read too
 * dark as text on the dark theme's call screen, so they are lightened there.
 */
private fun swipeHintColor(color: Color, isDark: Boolean): Color =
    if (isDark) lerp(color, Color.White, 0.45f) else color

@Composable
fun HorizontalSwipeToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val coroutineScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val density = LocalDensity.current
    val view = LocalView.current
    val isDark = isSystemInDarkTheme()

    val trackHeight = 96.dp
    val maxHandleWidth = 110.dp
    val handleHeight = 72.dp
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    val trackWidth = with(density) { trackWidthPx.toDp() }
    val handleWidth = if (trackWidthPx > 0f) (trackWidth * 0.32f).coerceAtMost(maxHandleWidth) else maxHandleWidth
    val handleWidthPx = with(density) { handleWidth.toPx() }

    val maxDrag by remember(trackWidthPx, handleWidthPx) {
        derivedStateOf {
            if (trackWidthPx > 0f) (trackWidthPx / 2f) - (handleWidthPx / 2f) - with(density) { 12.dp.toPx() }
            else 0f
        }
    }
    val triggerThreshold = maxDrag * 0.85f

    val dragProgress = remember { derivedStateOf { if (maxDrag > 0f) offsetX.value / maxDrag else 0f } }
    val dragNormal = remember { derivedStateOf { abs(dragProgress.value) } }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    
    val handlePulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "handlePulse"
    )

    val hintAlpha by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hintAlpha"
    )

    val answerGreen = MaterialTheme.callColors.answer
    val declineRed = MaterialTheme.callColors.decline
    val glassBackdrop = LocalGlassBackdrop.current
    val idleColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f) 
                   else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)

    val handleBgColor by animateColorAsState(
        targetValue = when {
            dragProgress.value > 0.1f -> answerGreen
            dragProgress.value < -0.1f -> declineRed
            else -> if (isDark) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
        },
        label = "handleColor"
    )

    val iconTint by animateColorAsState(
        targetValue = if (dragNormal.value > 0.1f) MaterialTheme.callColors.onAnswer
                     else if (isDark) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        label = "iconTint"
    )
    
    // The call-end glyph isn't the call glyph rotated 180 degrees, it's a different icon
    // with its own resting orientation. Swapping to it at the same instant its own
    // rotation formula reaches 0 (the drag's very start, not partway through, see the
    // icon swap below) means it never inherits a nonzero angle from the call glyph, so
    // there's nothing to reset and no jump to see: both read 0 at that instant either way.
    val iconRotation by remember { derivedStateOf { dragProgress.value * 135f } }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(trackHeight)
            .padding(horizontal = 16.dp)
            .onSizeChanged { trackWidthPx = it.width.toFloat() }
            .glassTrack(glassBackdrop, CircleShape, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f), CircleShape)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.action_decline),
                modifier = Modifier
                    .weight(1f)
                    .alpha((1f - (dragProgress.value * -2f).coerceIn(0f, 1f)) * hintAlpha),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = swipeHintColor(declineRed, isDark),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.width(handleWidth))

            Text(
                stringResource(R.string.action_answer),
                modifier = Modifier
                    .weight(1f)
                    .alpha((1f - (dragProgress.value * 2f).coerceIn(0f, 1f)) * hintAlpha),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = swipeHintColor(answerGreen, isDark),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .graphicsLayer {
                    val idleFactor = (1f - dragNormal.value * 5f).coerceIn(0f, 1f)
                    scaleX = 1f + (handlePulseScale - 1f) * idleFactor
                    scaleY = 1f + (handlePulseScale - 1f) * idleFactor
                }
                .width(handleWidth)
                .height(handleHeight)
                .glassOr(glassBackdrop, CircleShape, handleBgColor)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            coroutineScope.launch {
                                when {
                                    offsetX.value > triggerThreshold -> {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                        onAnswer()
                                    }
                                    offsetX.value < -triggerThreshold -> {
                                        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                                        onDecline()
                                    }
                                    else -> offsetX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium))
                                }
                            }
                        },
                        // An interrupted gesture (system gesture, second finger) puts the handle back.
                        onDragCancel = {
                            coroutineScope.launch { offsetX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)) }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            coroutineScope.launch { 
                                val newOffset = (offsetX.value + dragAmount).coerceIn(-maxDrag * 1.1f, maxDrag * 1.1f)
                                offsetX.snapTo(newOffset) 
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            // Same glyph both ways, just rotating the other way: swapping to a visually
            // different call-end icon is what read as a flip, no matter when the swap
            // happened. The colour and label already say which action is which.
            Icon(
                Icons.Default.Call,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer {
                        rotationZ = iconRotation
                    }
            )
        }
    }
}

@Composable
fun VerticalSwipeToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    
    val coroutineScope = rememberCoroutineScope()
    val offsetY = remember { Animatable(0f) }
    val density = LocalDensity.current
    val view = LocalView.current
    val isDark = isSystemInDarkTheme()

    val trackHeight = if (isLandscape) 180.dp else 240.dp
    val trackWidth = if (isLandscape) 72.dp else 84.dp
    val handleSize = if (isLandscape) 64.dp else 72.dp
    val maxDrag = with(density) { (trackHeight / 2f - handleSize / 2f - 8.dp).toPx() }
    val triggerThreshold = maxDrag * 0.75f

    val dragProgress = remember { derivedStateOf { if (maxDrag > 0f) offsetY.value / maxDrag else 0f } }
    val dragNormal = remember { derivedStateOf { abs(dragProgress.value) } }

    val infiniteTransition = rememberInfiniteTransition(label = "vertPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "vertPulseScale"
    )

    val answerGreen = MaterialTheme.callColors.answer
    val declineRed = MaterialTheme.callColors.decline
    val glassBackdrop = LocalGlassBackdrop.current

    val handleBgColor by animateColorAsState(
        targetValue = when {
            dragProgress.value < -0.15f -> answerGreen
            dragProgress.value > 0.15f -> declineRed
            else -> if (isDark) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
        },
        label = "vertHandleBg"
    )

    val iconTint by animateColorAsState(
        targetValue = when {
            dragProgress.value < -0.15f -> MaterialTheme.callColors.onAnswer
            dragProgress.value > 0.15f -> MaterialTheme.callColors.onDecline
            else -> if (isDark) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
        },
        label = "vertIconTint"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(trackHeight + 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .glassTrack(glassBackdrop, RoundedCornerShape(42.dp), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                .clip(RoundedCornerShape(42.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), RoundedCornerShape(42.dp)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
                    .alpha((0.85f + (dragProgress.value * -1.5f)).coerceIn(0.15f, 1f)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.KeyboardArrowUp,
                    contentDescription = null,
                    tint = swipeHintColor(answerGreen, isDark),
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    stringResource(R.string.action_answer),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = swipeHintColor(answerGreen, isDark)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .alpha((0.85f + (dragProgress.value * 1.5f)).coerceIn(0.15f, 1f)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    stringResource(R.string.action_decline),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = swipeHintColor(declineRed, isDark)
                )
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = swipeHintColor(declineRed, isDark),
                    modifier = Modifier.size(24.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(0, offsetY.value.roundToInt()) }
                    .graphicsLayer {
                        val idleFactor = (1f - dragNormal.value * 4f).coerceIn(0f, 1f)
                        scaleX = 1f + (pulseScale - 1f) * idleFactor
                        scaleY = 1f + (pulseScale - 1f) * idleFactor
                    }
                    .size(handleSize)
                    .glassOr(glassBackdrop, CircleShape, handleBgColor)
                    .clip(CircleShape)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                coroutineScope.launch {
                                    when {
                                        offsetY.value < -triggerThreshold -> {
                                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                            onAnswer()
                                        }
                                        offsetY.value > triggerThreshold -> {
                                            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                                            onDecline()
                                        }
                                        else -> offsetY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium))
                                    }
                                }
                            },
                            // An interrupted gesture (system gesture, second finger) puts the handle back.
                            onDragCancel = {
                                coroutineScope.launch { offsetY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)) }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                coroutineScope.launch {
                                    val newOffset = (offsetY.value + dragAmount).coerceIn(-maxDrag * 1.1f, maxDrag * 1.1f)
                                    offsetY.snapTo(newOffset)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                // Same glyph both ways, just rotating the other way: swapping to a visually
                // different call-end icon is what read as a flip, no matter when the swap
                // happened. The colour and label already say which action is which.
                Icon(
                    Icons.Default.Call,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier
                        .size(32.dp)
                        .graphicsLayer {
                            rotationZ = dragProgress.value * -90f
                        }
                )
            }
        }
    }
}

@Composable
fun IPhoneSwipeToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit, onMessage: (() -> Unit)?) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    
    val coroutineScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val density = LocalDensity.current
    val view = LocalView.current
    val isDark = isSystemInDarkTheme()
    
    val trackWidth = 320.dp
    val trackHeight = 84.dp
    val handleSize = 68.dp
    val handlePadding = 8.dp
    
    val trackWidthPx = with(density) { trackWidth.toPx() }
    val handleSizePx = with(density) { handleSize.toPx() }
    val handlePaddingPx = with(density) { handlePadding.toPx() }
    
    val maxDrag = trackWidthPx - handleSizePx - (handlePaddingPx * 2)
    val glassBackdrop = LocalGlassBackdrop.current

    val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "offset"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 16.dp else 48.dp),
        modifier = Modifier.padding(bottom = if (isLandscape) 12.dp else 60.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(if (isLandscape) 0.6f else 0.8f),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onDecline,
                    modifier = Modifier
                        .size(if (isLandscape) 48.dp else 60.dp)
                        .glassTrack(glassBackdrop, CircleShape, MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.15f else 0.1f))
                ) {
                    Icon(
                        Icons.Default.CallEnd,
                        contentDescription = stringResource(R.string.action_decline),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    stringResource(R.string.action_decline),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (onMessage != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onMessage,
                        modifier = Modifier
                            .size(if (isLandscape) 48.dp else 60.dp)
                            .glassTrack(glassBackdrop, CircleShape, MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.15f else 0.1f))
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Message,
                            contentDescription = stringResource(R.string.action_message),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        stringResource(R.string.action_message),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .width(if (isLandscape) 280.dp else trackWidth)
                .height(if (isLandscape) 72.dp else trackHeight)
                .glassTrack(glassBackdrop, CircleShape, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.3f else 0.5f))
                .clip(CircleShape)
                .border(
                    1.dp, 
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), 
                    CircleShape
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            val baseTextColor = MaterialTheme.colorScheme.onSurface
            val shimmerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
            
            val brush = Brush.linearGradient(
                colors = listOf(shimmerColor, baseTextColor, shimmerColor),
                start = Offset(trackWidthPx * shimmerOffset - 150f, 0f),
                end = Offset(trackWidthPx * shimmerOffset + 150f, 0f)
            )

            Text(
                text = stringResource(R.string.slide_to_answer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = handleSize + 16.dp)
                    .graphicsLayer { alpha = (1f - (offsetX.value / maxDrag)).coerceIn(0f, 1f) },
                style = MaterialTheme.typography.titleMedium.copy(
                    brush = brush,
                    fontWeight = FontWeight.Medium
                ),
                textAlign = TextAlign.Start
            )

            Box(
                modifier = Modifier
                    .padding(start = handlePadding)
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .size(handleSize)
                    .glassOr(glassBackdrop, CircleShape, MaterialTheme.colorScheme.primaryContainer)
                    .clip(CircleShape)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                coroutineScope.launch {
                                    if (offsetX.value > maxDrag * 0.85f) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                        onAnswer()
                                    } else {
                                        offsetX.animateTo(0f, spring(dampingRatio = 0.8f))
                                    }
                                }
                            },
                            // An interrupted gesture (system gesture, second finger) puts the handle back.
                            onDragCancel = {
                                coroutineScope.launch { offsetX.animateTo(0f, spring(dampingRatio = 0.8f)) }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                coroutineScope.launch {
                                    offsetX.snapTo((offsetX.value + dragAmount).coerceIn(0f, maxDrag))
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Call,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

@Composable
fun CallWaitingButtons(
    onAnswerHold: () -> Unit,
    onEndAndAnswer: () -> Unit,
    onDecline: () -> Unit
) {
    val glassBackdrop = LocalGlassBackdrop.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onAnswerHold,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).glass(glassBackdrop, CircleShape, MaterialTheme.callColors.answer),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = glassContainerColor(glassBackdrop, MaterialTheme.callColors.answer),
                contentColor = MaterialTheme.callColors.onAnswer
            )
        ) {
            Icon(Icons.Default.PauseCircle, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(stringResource(R.string.call_waiting_answer_hold), fontWeight = FontWeight.Bold)
        }

        Button(
            onClick = onEndAndAnswer,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).glass(glassBackdrop, CircleShape, MaterialTheme.colorScheme.secondaryContainer),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = glassContainerColor(glassBackdrop, MaterialTheme.colorScheme.secondaryContainer),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        ) {
            Icon(Icons.Default.SwapCalls, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(stringResource(R.string.call_waiting_end_and_answer), fontWeight = FontWeight.Bold)
        }

        TextButton(
            onClick = onDecline,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(Icons.Default.CallEnd, contentDescription = null, tint = MaterialTheme.callColors.decline, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.action_decline), color = MaterialTheme.callColors.decline, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun IncomingCallButtons(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val declineColor = MaterialTheme.callColors.decline
    val answerColor = MaterialTheme.callColors.answer
    val onDeclineColor = MaterialTheme.callColors.onDecline
    val onAnswerColor = MaterialTheme.callColors.onAnswer

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "halo"
    )

    val buttonSize = 84.dp
    val iconSize = 36.dp
    val glassBackdrop = LocalGlassBackdrop.current

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(bottom = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FilledIconButton(
                onClick = onDecline,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = glassContainerColor(glassBackdrop, declineColor),
                    contentColor = onDeclineColor
                ),
                modifier = Modifier.size(buttonSize).glass(glassBackdrop, CircleShape, declineColor)
            ) {
                Icon(
                    Icons.Default.CallEnd,
                    contentDescription = stringResource(R.string.action_decline),
                    modifier = Modifier.size(iconSize)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.action_decline),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLargeEmphasized
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(buttonSize)
                        .scale(1f + (1f - haloAlpha / 0.28f) * 0.5f)
                        .background(answerColor.copy(alpha = haloAlpha), CircleShape)
                )

                FilledIconButton(
                    onClick = onAnswer,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = glassContainerColor(glassBackdrop, answerColor),
                        contentColor = onAnswerColor
                    ),
                    modifier = Modifier.size(buttonSize).scale(scale).glass(glassBackdrop, CircleShape, answerColor)
                ) {
                    Icon(
                        Icons.Default.Call,
                        contentDescription = stringResource(R.string.action_answer),
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.action_answer),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLargeEmphasized
            )
        }
    }
}

private val OtherCallNameMinFontSize = 10.sp
private val MinHeroAvatarSize = 56.dp
// What the details keep clear of the buttons under them.
private val HeroBottomClearance = 20.dp

/**
 * The avatar above [details], at [fullAvatarSize] while both fit in the height given, smaller (down to
 * a minimum) when they would not, and left out when even that does not fit, so that what is under
 * the details is never run into.
 */
@Composable
private fun HeroFittingAvatar(
    fullAvatarSize: Dp,
    avatar: @Composable () -> Unit,
    details: @Composable () -> Unit
) {
    SubcomposeLayout { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val detailsPlaceables = subcompose("details", details).map { it.measure(loose) }
        val detailsHeight = detailsPlaceables.sumOf { it.height }
        // The avatar is followed by its own spacing, 20.dp at most, and the details keep a little
        // clear of what is under them.
        val room = constraints.maxHeight - detailsHeight - 20.dp.roundToPx() - HeroBottomClearance.roundToPx()
        val avatarSize = if (constraints.maxHeight == Constraints.Infinity) {
            fullAvatarSize
        } else {
            room.toDp().coerceIn(MinHeroAvatarSize, fullAvatarSize)
        }
        fun measureAvatar(key: String, size: Dp) = subcompose(key) {
            CompositionLocalProvider(LocalHeroAvatarSize provides size, content = avatar)
        }.map { it.measure(loose) }
        var avatarPlaceables = measureAvatar("avatar", avatarSize)
        if (constraints.maxHeight != Constraints.Infinity) {
            // The avatar takes a little more than its size (the rings around it while it rings, its
            // spacing), in a part that grows with it and a part that does not: measured at two sizes,
            // the size that fills the room exactly follows.
            val target = constraints.maxHeight - detailsHeight - HeroBottomClearance.roundToPx()
            val slot = avatarPlaceables.sumOf { it.height }
            if (slot > target) {
                val smallest = measureAvatar("avatarSmallest", MinHeroAvatarSize)
                val smallestSlot = smallest.sumOf { it.height }
                avatarPlaceables = when {
                    // Even at its smallest it would run the details into the buttons: it gives way.
                    smallestSlot > target -> emptyList()
                    slot == smallestSlot || avatarSize <= MinHeroAvatarSize -> smallest
                    else -> {
                        val fitting = MinHeroAvatarSize + (avatarSize - MinHeroAvatarSize) *
                            ((target - smallestSlot).toFloat() / (slot - smallestSlot))
                        measureAvatar("avatarFitting", fitting.coerceIn(MinHeroAvatarSize, avatarSize))
                    }
                }
            }
        }
        val avatarHeight = avatarPlaceables.sumOf { it.height }
        val width = (avatarPlaceables + detailsPlaceables).maxOf { it.width }
        // The clearance is part of the height, under the details: centred in its room, the block
        // would otherwise split it between above and below.
        val height = if (constraints.maxHeight == Constraints.Infinity) {
            avatarHeight + detailsHeight
        } else {
            (avatarHeight + detailsHeight + HeroBottomClearance.roundToPx()).coerceAtMost(constraints.maxHeight)
        }
        layout(width, height) {
            var y = 0
            (avatarPlaceables + detailsPlaceables).forEach {
                it.placeRelative((width - it.width) / 2, y)
                y += it.height
            }
        }
    }
}

private val StatusPillSimGap = 12.dp
private val StatusPillCorner = 20.dp
private val StatusPillLineGap = 6.dp

/**
 * The status bubble's content: [status], with [sim] at its end when that does not make the status
 * take more lines, else under it, so that neither is squeezed into the other's room.
 */
@Composable
private fun StatusPillContent(
    status: @Composable () -> Unit,
    sim: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier
) {
    Layout(
        content = {
            status()
            sim?.invoke()
        },
        modifier = modifier
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val simPlaceable = measurables.getOrNull(1)?.measure(loose)
        val gap = StatusPillSimGap.roundToPx()
        // Beside the status when that costs it no extra line, else under it.
        val besides = simPlaceable == null || run {
            val narrower = constraints.maxWidth - simPlaceable.width - gap
            narrower > 0 && measurables[0].maxIntrinsicHeight(narrower) <= measurables[0].maxIntrinsicHeight(constraints.maxWidth)
        }
        if (besides) {
            val statusPlaceable = measurables[0].measure(
                loose.copy(maxWidth = constraints.maxWidth - (simPlaceable?.let { it.width + gap } ?: 0))
            )
            val width = statusPlaceable.width + (simPlaceable?.let { it.width + gap } ?: 0)
            val height = maxOf(statusPlaceable.height, simPlaceable?.height ?: 0)
            layout(width, height) {
                statusPlaceable.placeRelative(0, (height - statusPlaceable.height) / 2)
                simPlaceable?.placeRelative(statusPlaceable.width + gap, (height - simPlaceable.height) / 2)
            }
        } else {
            val statusPlaceable = measurables[0].measure(loose)
            val lineGap = StatusPillLineGap.roundToPx()
            val width = maxOf(statusPlaceable.width, simPlaceable!!.width)
            layout(width, statusPlaceable.height + lineGap + simPlaceable.height) {
                statusPlaceable.placeRelative((width - statusPlaceable.width) / 2, 0)
                simPlaceable.placeRelative((width - simPlaceable.width) / 2, statusPlaceable.height + lineGap)
            }
        }
    }
}

/**
 * The translucent tracks and rings of the answer controls: [color] over the screen as before, or,
 * on glass, the neutral glass of the bars, which [color] would leave too faint to see.
 */
@Composable
private fun Modifier.glassTrack(backdrop: Backdrop?, shape: Shape, color: Color): Modifier =
    if (backdrop == null) background(color, shape)
    else glass(backdrop, shape, MaterialTheme.colorScheme.surfaceContainer, GlassNeutralAlpha)

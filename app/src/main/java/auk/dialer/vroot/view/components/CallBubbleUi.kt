package auk.dialer.vroot.view.components

import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import auk.dialer.vroot.controller.util.decline
import auk.dialer.vroot.controller.journal.noted
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.CallSession
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.hiddenCallerLabel
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.controller.util.callerLabel
import auk.dialer.vroot.view.screen.callAudioRouteIcon
import auk.dialer.vroot.view.screen.callAudioRouteLabel
import auk.dialer.vroot.view.screen.callButtonsShowAction
import auk.dialer.vroot.view.screen.callStatusText
import auk.dialer.vroot.view.screen.formatDuration
import auk.dialer.vroot.view.screen.writeMessage
import auk.dialer.vroot.view.theme.AukDurations
import auk.dialer.vroot.view.theme.AukEasing
import auk.dialer.vroot.view.theme.AukMotion
import auk.dialer.vroot.view.theme.AukShapeDefaults
import auk.dialer.vroot.view.theme.LocalCardRoundness
import auk.dialer.vroot.view.theme.aukCornerDp
import auk.dialer.vroot.view.theme.callColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** The bubble's window, with room around the bubble for its shadow. */
val CallBubbleSize = DpSize(80.dp, 88.dp)
/** The panel's window, its shadow's room included. */
val CallBubblePanelWidth = 292.dp

private val BubbleDiameter = 64.dp
private val BubbleTop = 6.dp
private val BubbleRing = 4.dp
private val PanelButtonSize = 54.dp
// Kept around the panel in its window, whose edges would cut its shadow.
private val ShadowRoom = 12.dp

private data class BubbleCaller(val name: String, val photoUri: String?, val isContact: Boolean, val tag: String? = null)

/** Who the call is with: the contact, else the number, or what stands for one that does not show. */
@Composable
private fun rememberCaller(call: Call): BubbleCaller {
    val context = LocalContext.current
    val contacts = koinInject<IContactsRepository>()
    val tags = koinInject<NumberTagStore>()
    val privacy = LocalPrivacyMask.current
    val number = remember(call) { call.details.handle?.schemeSpecificPart.orEmpty() }
    val unnamed = remember(call, privacy) { callerLabel(context, call.details) ?: privacy.number(number) }
    val known by produceState<BubbleCaller?>(null, call, unnamed) {
        value = if (number.isEmpty()) null else withContext(Dispatchers.IO) {
            runCatching { contacts.getContactByNumber(number) }.noted { "bubble" }.getOrNull()?.let { BubbleCaller(it.name, it.photoUri, isContact = true) }
                ?: runCatching { tags.find(number) }.noted { "bubble" }.getOrNull()?.let { BubbleCaller(unnamed, null, isContact = false, tag = privacy.text(it.label)) }
        }
    }
    return known ?: BubbleCaller(unnamed, null, isContact = false)
}

/** Grows in as [visible] says and shrinks back out, [onGone] being called at the end of that. */
@Composable
private fun bubbleTransition(visible: MutableTransitionState<Boolean>, onGone: () -> Unit): Pair<() -> Float, () -> Float> {
    val transition = rememberTransition(visible, label = "CallBubble")
    val scale = transition.animateFloat({ if (targetState) AukMotion.spatialDefault() else AukMotion.effectsDefault() }, label = "scale") { if (it) 1f else 0f }
    val alpha = transition.animateFloat({ AukMotion.effectsDefault() }, label = "alpha") { if (it) 1f else 0f }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState && !visible.targetState) onGone()
    }
    return { scale.value } to { alpha.value }
}

/** The caller's picture with the call's running time, or what the call is doing, under it. */
@Composable
fun CallBubbleContent(session: CallSession, visible: MutableTransitionState<Boolean>, pressed: Boolean, onGone: () -> Unit) {
    val caller = rememberCaller(session.call)
    val seconds = rememberCallSeconds(session.connectTimeMillis)
    val audioState by CallService.audioState.collectAsState()
    val (scale, alpha) = bubbleTransition(visible, onGone)
    val pressScale by animateFloatAsState(if (pressed) 0.92f else 1f, AukMotion.pressFeedback(), label = "press")
    val status = callStatusText(session.state, seconds)
    val callName = LocalPrivacyMask.current.name(caller.name)
    val openLabel = stringResource(R.string.call_bubble_description, callName)

    val ringing = session.state == Call.STATE_RINGING

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val shown = (0.4f + 0.6f * scale()) * pressScale
                scaleX = shown
                scaleY = shown
                this.alpha = alpha().coerceIn(0f, 1f)
                clip = false
            }
            .semantics(mergeDescendants = true) {
                contentDescription = openLabel
                stateDescription = status
            },
        contentAlignment = Alignment.TopCenter
    ) {
        if (ringing) RingingHalo()
        Surface(
            modifier = Modifier
                .padding(top = BubbleTop)
                .size(BubbleDiameter),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = bubbleBorder(),
            shadowElevation = AukElevation.Floating
        ) {
            val picture = Modifier
                .padding(BubbleRing)
                .fillMaxSize()
            if (caller.isContact) {
                AukAvatar(name = caller.name, photoUri = caller.photoUri, modifier = picture, shape = CircleShape)
            } else {
                // Anyone else as the call screen shows them.
                Box(
                    modifier = picture.background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(34.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (audioState?.isMuted == true) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 6.dp)
                    .size(24.dp),
                shape = CircleShape,
                border = ringBorder(),
                color = MaterialTheme.callColors.decline,
                contentColor = MaterialTheme.callColors.onDecline,
                shadowElevation = AukElevation.Raised
            ) {
                Icon(Icons.Default.MicOff, contentDescription = null, modifier = Modifier.padding(5.dp))
            }
        }

        val onHold = session.state == Call.STATE_HOLDING
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 7.dp)
                .height(22.dp),
            shape = CircleShape,
            border = ringBorder(),
            color = when {
                onHold -> MaterialTheme.callColors.holdContainer
                ringing -> MaterialTheme.callColors.answer
                else -> MaterialTheme.colorScheme.primaryContainer
            },
            contentColor = when {
                onHold -> MaterialTheme.callColors.onHoldContainer
                ringing -> MaterialTheme.callColors.onAnswer
                else -> MaterialTheme.colorScheme.onPrimaryContainer
            },
            shadowElevation = AukElevation.Raised
        ) {
            Box(modifier = Modifier.padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                when (session.state) {
                    // Sized to the pill, which stays the same whatever the phone's text size.
                    Call.STATE_ACTIVE -> Text(
                        text = formatDuration(seconds),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = with(LocalDensity.current) { 11.dp.toSp() },
                            lineHeight = with(LocalDensity.current) { 14.dp.toSp() },
                            letterSpacing = with(LocalDensity.current) { 0.dp.toSp() },
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    else -> Icon(
                        if (onHold) Icons.Default.Pause else Icons.Rounded.Call,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/** Waves going out from the bubble while the call rings. */
@Composable
private fun RingingHalo() {
    val color = MaterialTheme.callColors.answer
    val wave = rememberInfiniteTransition(label = "RingingHalo").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(AukDurations.ExtraLong4, easing = AukEasing.StandardDecelerate)),
        label = "wave"
    )
    Box(
        modifier = Modifier
            .size(CallBubbleSize.width, BubbleTop * 2 + BubbleDiameter)
            .drawBehind {
                val from = BubbleDiameter.toPx() / 2
                drawCircle(
                    color = color,
                    radius = from + (size.minDimension / 2 - from) * wave.value,
                    alpha = 0.7f * (1f - wave.value)
                )
            }
    )
}

/** The controls the bubble opens beside itself, growing from the side it is on. */
@Composable
fun CallBubblePanel(
    session: CallSession,
    visible: MutableTransitionState<Boolean>,
    fromRight: Boolean,
    onOpenCall: () -> Unit,
    onClose: () -> Unit,
    onGone: () -> Unit
) {
    // What it was opened for stays while it shrinks away, whatever its button made of the call.
    var shown by remember { mutableStateOf(session) }
    if (visible.targetState) shown = session
    val caller = rememberCaller(shown.call)
    val (scale, alpha) = bubbleTransition(visible, onGone)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val size = 0.6f + 0.4f * scale()
                scaleX = size
                scaleY = size
                this.alpha = alpha().coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(if (fromRight) 1f else 0f, 0.5f)
                clip = false
            }
            .padding(ShadowRoom),
        shape = RoundedCornerShape(aukCornerDp(AukShapeDefaults.BaseExtraLarge, LocalCardRoundness.current)),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = bubbleBorder(),
        shadowElevation = AukElevation.Floating
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(
                    text = LocalPrivacyMask.current.name(caller.name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    // The bubble next to it has the running time.
                    text = when {
                        shown.state == Call.STATE_RINGING -> listOfNotNull(callStatusText(shown.state, seconds = 0), caller.tag).joinToString(" · ")
                        shown.state != Call.STATE_ACTIVE -> callStatusText(shown.state, seconds = 0)
                        caller.isContact -> LocalPrivacyMask.current.number(shown.call.details.handle?.schemeSpecificPart.orEmpty())
                        else -> stringResource(R.string.notif_active_call)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (shown.state == Call.STATE_RINGING) RingingButtons(shown.call, onOpenCall, onClose) else CallButtons(shown.call, onOpenCall)
            }
        }
    }
}

@Composable
private fun RingingButtons(call: Call, onOpenCall: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    PanelButton(
        icon = Icons.Default.CallEnd,
        label = stringResource(R.string.action_decline),
        container = MaterialTheme.callColors.decline,
        content = MaterialTheme.callColors.onDecline,
        haptic = HapticFeedbackConstantsCompat.REJECT,
        onClick = {
            onClose()
            runCatching { call.decline() }.noted { "bubble" }
        }
    )
    if (hiddenCallerLabel(context, call.details) == null) {
        PanelButton(
            icon = Icons.AutoMirrored.Filled.Message,
            label = stringResource(R.string.action_message),
            onClick = { writeMessage(context, call.details.handle?.schemeSpecificPart.orEmpty()) }
        )
    }
    PanelButton(
        icon = Icons.Default.OpenInFull,
        label = stringResource(R.string.ongoing_call_return),
        onClick = onOpenCall
    )
    PanelButton(
        icon = Icons.Default.Call,
        label = stringResource(R.string.action_answer),
        container = MaterialTheme.callColors.answer,
        content = MaterialTheme.callColors.onAnswer,
        haptic = HapticFeedbackConstantsCompat.CONFIRM,
        onClick = {
            onClose()
            CallService.answerRingingCall(endActive = false)
        }
    )
}

@Composable
private fun CallButtons(call: Call, onOpenCall: () -> Unit) {
    val prefs = koinInject<PreferenceManager>()
    val audioState by CallService.audioState.collectAsState()
    val showAction = remember { prefs.callButtonsShowAction() }
    val muted = audioState?.isMuted == true
    PanelButton(
        icon = if (muted != showAction) Icons.Default.MicOff else Icons.Default.Mic,
        label = stringResource(if (muted) R.string.action_unmute else R.string.action_mute),
        active = muted,
        onClick = CallService::toggleMute
    )
    val route = audioState?.route ?: CallAudioState.ROUTE_EARPIECE
    val nextRoute = audioState?.let(CallService::nextAudioRoute) ?: route
    PanelButton(
        icon = callAudioRouteIcon(if (showAction) nextRoute else route),
        label = callAudioRouteLabel(nextRoute),
        active = route == CallAudioState.ROUTE_SPEAKER || route == CallAudioState.ROUTE_BLUETOOTH,
        onClick = CallService::cycleAudioRoute
    )
    PanelButton(
        icon = Icons.Default.OpenInFull,
        label = stringResource(R.string.ongoing_call_return),
        onClick = onOpenCall
    )
    PanelButton(
        icon = Icons.Default.CallEnd,
        label = stringResource(R.string.action_end_call),
        container = MaterialTheme.callColors.decline,
        content = MaterialTheme.callColors.onDecline,
        haptic = HapticFeedbackConstantsCompat.REJECT,
        onClick = {
            runCatching { call.disconnect() }.noted { "bubble" }
        }
    )
}

/** The outline the app's dialogs have, which sets the bubble apart from an app of its own colour. */
@Composable
private fun bubbleBorder() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

/** The bubble's ring carried around what sits on its edge, which would blend into a picture of its colour. */
@Composable
private fun ringBorder() = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh)

@Composable
private fun PanelButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    active: Boolean = false,
    container: Color = if (active) MaterialTheme.callColors.action else MaterialTheme.colorScheme.surfaceContainerLow,
    content: Color = if (active) MaterialTheme.callColors.onAction else MaterialTheme.colorScheme.onSurfaceVariant,
    haptic: Int = HapticFeedbackConstants.KEYBOARD_TAP
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, AukMotion.pressFeedback(), label = "PanelButtonScale")
    val containerColor by animateColorAsState(container, AukMotion.colorChange(), label = "PanelButtonContainer")
    val contentColor by animateColorAsState(content, AukMotion.colorChange(), label = "PanelButtonContent")

    Surface(
        onClick = {
            ViewCompat.performHapticFeedback(view, haptic)
            onClick()
        },
        modifier = Modifier
            .size(PanelButtonSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp))
        }
    }
}

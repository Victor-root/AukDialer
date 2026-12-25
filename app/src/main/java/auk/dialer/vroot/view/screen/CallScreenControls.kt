package auk.dialer.vroot.view.screen

import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.compose.ui.zIndex
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.text.TextAutoSize
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.GlassColouredAlpha
import auk.dialer.vroot.view.components.GlassNeutralAlpha
import auk.dialer.vroot.view.components.LocalGlassBackdrop
import auk.dialer.vroot.view.components.glass
import auk.dialer.vroot.view.components.glassContainerColor
import auk.dialer.vroot.view.theme.callColors

@Composable
fun callAudioRouteLabel(route: Int): String = when (route) {
    CallAudioState.ROUTE_SPEAKER -> stringResource(R.string.audio_route_speaker)
    CallAudioState.ROUTE_BLUETOOTH -> stringResource(R.string.audio_route_bluetooth)
    CallAudioState.ROUTE_WIRED_HEADSET -> stringResource(R.string.audio_route_headset)
    else -> stringResource(R.string.audio_route_handset)
}

@Composable
fun callAudioRouteIcon(route: Int): ImageVector = when (route) {
    CallAudioState.ROUTE_SPEAKER -> Icons.AutoMirrored.Filled.VolumeUp
    CallAudioState.ROUTE_BLUETOOTH -> Icons.Default.Bluetooth
    CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Default.Headset
    else -> ImageVector.vectorResource(id = R.drawable.ic_ear)
}

@Composable
fun CallActionButton(
    icon: ImageVector,
    isActive: Boolean,
    label: String,
    enabled: Boolean = true,
    compact: Boolean = false,
    isDanger: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "CallActionScale"
    )

    val restingRadius = if (compact) 22.dp else 28.dp
    val cornerRadius by animateFloatAsState(
        targetValue = if (isPressed) restingRadius.value * 1.6f else restingRadius.value,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "CallActionCorner"
    )

    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> scheme.surfaceContainerHigh.copy(alpha = 0.4f)
            isDanger && isActive -> MaterialTheme.callColors.decline
            isActive -> MaterialTheme.callColors.action
            else -> scheme.surfaceContainerHigh
        },
        label = "CallActionContainer"
    )

    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> scheme.onSurface.copy(alpha = 0.38f)
            isDanger && isActive -> MaterialTheme.callColors.onDecline
            isActive -> MaterialTheme.callColors.onAction
            else -> scheme.onSurfaceVariant
        },
        label = "CallActionContent"
    )

    // Tall enough to fit a two-line label (icon + line + line + padding) so every button in the
    // grid matches, whether its own label needs one line or two.
    val buttonHeight = if (compact) 76.dp else 84.dp
    val iconSize = if (compact) 22.dp else 26.dp

    val glassBackdrop = LocalGlassBackdrop.current
    val shape = RoundedCornerShape(cornerRadius.dp)
    Surface(
        onClick = {
            if (enabled) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        },
        modifier = modifier
            .heightIn(min = buttonHeight)
            .scale(scale)
            .glass(glassBackdrop, shape, containerColor, if (isActive) GlassColouredAlpha else GlassNeutralAlpha),
        enabled = enabled,
        shape = shape,
        color = glassContainerColor(glassBackdrop, containerColor),
        contentColor = contentColor,
        interactionSource = interactionSource
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                tint = contentColor
            )
            Spacer(modifier = Modifier.height(if (compact) 3.dp else 5.dp))
            val labelStyle = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
            // A label of one word that does not fit the button would be split in the middle
            // ("Haut-parle / ur" with large text): it stays on one line and shrinks instead.
            Text(
                text = label,
                style = labelStyle,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = contentColor,
                maxLines = if (' ' in label.trim()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = labelStyle.fontSize)
            )
        }
    }
}

@Composable
private fun EndCallButton(compact: Boolean, onEndCall: () -> Unit) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "endCallScale"
    )

    val barHeight = if (compact) 58.dp else 68.dp
    val glassBackdrop = LocalGlassBackdrop.current
    val decline = MaterialTheme.callColors.decline

    Surface(
        onClick = {
            ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.REJECT)
            onEndCall()
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 24.dp else 48.dp)
            .height(barHeight)
            .scale(buttonScale)
            .glass(glassBackdrop, CircleShape, decline),
        shape = CircleShape,
        color = glassContainerColor(glassBackdrop, decline),
        contentColor = MaterialTheme.callColors.onDecline,
        interactionSource = interactionSource
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.CallEnd,
                contentDescription = stringResource(R.string.action_end_call),
                modifier = Modifier.size(if (compact) 28.dp else 32.dp)
            )
        }
    }
}

@Composable
fun ActiveCallControls(
    callState: Int,
    isMuted: Boolean,
    audioState: CallAudioState?,
    showKeypad: Boolean,
    recordingEnabled: Boolean,
    isRecording: Boolean,
    compact: Boolean,
    onToggleMute: () -> Unit,
    onToggleKeypad: () -> Unit,
    onAudioClick: () -> Unit,
    onAddCall: () -> Unit,
    onToggleHold: () -> Unit,
    canMessage: Boolean,
    onMessage: () -> Unit,
    onToggleRecording: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier,
    order: List<CallButton> = CallButton.Default,
    // The toggles show what a press will do rather than what is on: [audioActionRoute] is the route
    // the audio button switches to, null when it opens a choice instead (Bluetooth).
    showAction: Boolean = false,
    audioActionRoute: Int? = null,
    // For the settings preview: lets each button be dragged to another place, the dragged one's row
    // drawn over the other so the button can pass over it.
    buttonModifier: (CallButton) -> Modifier = { Modifier },
    draggedButton: CallButton? = null
) {
    val audioRoute = audioState?.route ?: CallAudioState.ROUTE_EARPIECE
    val audioActive = audioRoute == CallAudioState.ROUTE_SPEAKER ||
        audioRoute == CallAudioState.ROUTE_BLUETOOTH
    val isHolding = callState == Call.STATE_HOLDING

    val cellSpacing = if (compact) 8.dp else 12.dp
    val rows = order.chunked(CallButtonsPerRow)

    @Composable
    fun RowScope.Button(button: CallButton) {
        val cell = Modifier.weight(1f).then(buttonModifier(button))
        when (button) {
            CallButton.AddCall -> CallActionButton(
                icon = Icons.Default.Add,
                isActive = false,
                label = stringResource(R.string.action_add_call),
                compact = compact,
                modifier = cell,
                onClick = onAddCall
            )
            CallButton.MessageOrRecord -> if (recordingEnabled) {
                CallActionButton(
                    icon = if (isRecording) Icons.Default.StopCircle else Icons.Default.FiberManualRecord,
                    isActive = isRecording,
                    isDanger = isRecording,
                    label = if (isRecording) stringResource(R.string.action_stop_recording) else stringResource(R.string.action_record),
                    compact = compact,
                    modifier = cell,
                    onClick = onToggleRecording
                )
            } else {
                CallActionButton(
                    icon = Icons.AutoMirrored.Filled.Message,
                    isActive = false,
                    label = stringResource(R.string.action_message),
                    enabled = canMessage,
                    compact = compact,
                    modifier = cell,
                    onClick = onMessage
                )
            }
            CallButton.Hold -> CallActionButton(
                icon = if (isHolding) Icons.Default.PlayArrow else Icons.Default.Pause,
                isActive = isHolding,
                label = if (isHolding) stringResource(R.string.action_resume) else stringResource(R.string.action_hold),
                compact = compact,
                modifier = cell,
                onClick = onToggleHold
            )
            // The highlight always says whether the microphone is off; the icon and the label say
            // either that, or what a press does.
            CallButton.Mute -> CallActionButton(
                icon = if (isMuted != showAction) Icons.Default.MicOff else Icons.Default.Mic,
                isActive = isMuted,
                label = if (showAction && isMuted) stringResource(R.string.action_unmute) else stringResource(R.string.action_mute),
                compact = compact,
                modifier = cell,
                onClick = onToggleMute
            )
            CallButton.Keypad -> CallActionButton(
                icon = Icons.Default.Dialpad,
                isActive = showKeypad,
                label = stringResource(R.string.action_keypad),
                compact = compact,
                modifier = cell,
                onClick = onToggleKeypad
            )
            CallButton.Audio -> {
                val shownRoute = if (showAction) audioActionRoute ?: audioRoute else audioRoute
                CallActionButton(
                    icon = callAudioRouteIcon(shownRoute),
                    isActive = audioActive,
                    label = callAudioRouteLabel(shownRoute),
                    compact = compact,
                    modifier = cell,
                    onClick = onAudioClick
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        // With the keypad open only the row with its button stays: alongside the header above,
        // there isn't room for the keypad and both rows at once.
        rows.filter { !showKeypad || CallButton.Keypad in it }.forEachIndexed { index, row ->
            if (index > 0) Spacer(modifier = Modifier.height(cellSpacing))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (draggedButton in row) 1f else 0f),
                horizontalArrangement = Arrangement.spacedBy(cellSpacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { button -> key(button) { Button(button) } }
            }
        }

        Spacer(modifier = Modifier.height(if (compact) 16.dp else 24.dp))
        EndCallButton(compact = compact, onEndCall = onEndCall)
    }
}

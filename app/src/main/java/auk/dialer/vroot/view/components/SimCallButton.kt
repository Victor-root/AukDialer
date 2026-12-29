package auk.dialer.vroot.view.components

import android.telecom.PhoneAccountHandle
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.modal.data.CallLine
import auk.dialer.vroot.view.theme.callButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

val SimCallButtonWidth = 148.dp

private val CallIconSize = 32.dp

/** The lines found last time, shown at once while they are asked for again. */
private var lastCallLines: List<CallLine> = emptyList()

/** The lines a call can go out on, by SIM number. */
@Composable
fun rememberCallLines(): List<CallLine> {
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()
    // Asked of the telephony service, a call out of the process: not on the main thread.
    val lines by produceState(lastCallLines, settingsState) {
        value = withContext(Dispatchers.IO) { SimBadges.callLines(context, prefs) }
        lastCallLines = value
    }
    return lines
}

/** The dialpad's call button on a phone with two SIMs: each half calls on the SIM drawn on it. */
@Composable
fun SimCallButton(
    lines: List<CallLine>,
    onCall: (PhoneAccountHandle) -> Unit,
    overGlass: Boolean,
    modifier: Modifier = Modifier
) {
    val presses = remember(lines.size) { List(lines.size) { MutableInteractionSource() } }
    val pressed = presses.map { it.collectIsPressedAsState().value }
    val cornerRadius by animateDpAsState(
        targetValue = if (pressed.any { it }) 20.dp else 28.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "SimCallButtonShape"
    )
    val shape = NotchedShape(cornerRadius)
    val colors = MaterialTheme.callButtonColors
    Surface(
        modifier = modifier.then(if (overGlass) Modifier.overGlass(shape) else Modifier),
        shape = shape,
        color = if (overGlass) overGlassTint(colors.container, coloured = true) else colors.container,
        contentColor = colors.onContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(modifier = Modifier.fillMaxSize()) {
                lines.forEachIndexed { index, line ->
                    val highlight by animateFloatAsState(
                        targetValue = if (pressed[index]) 0.12f else 0f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "SimCallButtonHalf"
                    )
                    val description = stringResource(
                        R.string.content_desc_call_with_sim,
                        SimBadges.label(LocalContext.current, line.sim)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .drawBehind { drawRect(colors.onContainer, alpha = highlight) }
                            .clickable(
                                interactionSource = presses[index],
                                indication = null,
                                role = Role.Button,
                                onClick = { onCall(line.account) }
                            )
                            .semantics { contentDescription = description }
                            // Centred in the room the handset leaves.
                            .padding(
                                start = if (index == 0) 0.dp else CallIconSize / 2,
                                end = if (index == 0) CallIconSize / 2 else 0.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        SimBadgeIcon(
                            sim = line.sim,
                            modifier = Modifier.clearAndSetSemantics {},
                            height = 22.dp,
                            outline = colors.onContainer
                        )
                    }
                }
            }
            Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(CallIconSize))
        }
    }
}

/** A rounded rectangle parted in its middle by a notch at the top and one at the bottom. */
private class NotchedShape(private val cornerRadius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val notchWidth = 2.dp.toPx()
        val notchHeight = size.height * 0.22f
        val left = (size.width - notchWidth) / 2f
        val body = Path().apply {
            addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(cornerRadius.toPx())))
        }
        val notches = Path().apply {
            addRect(Rect(left, 0f, left + notchWidth, notchHeight))
            addRect(Rect(left, size.height - notchHeight, left + notchWidth, size.height))
        }
        Outline.Generic(Path.combine(PathOperation.Difference, body, notches))
    }
}

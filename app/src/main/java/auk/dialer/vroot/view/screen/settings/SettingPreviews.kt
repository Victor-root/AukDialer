package auk.dialer.vroot.view.screen.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.settingsIconShape
import auk.dialer.vroot.view.theme.accentColorFromSeed
import auk.dialer.vroot.view.theme.aukAvatarShape
import auk.dialer.vroot.view.theme.callColors

/** How to handle what is above it, in a few words beside the [icon] of what to hold. */
@Composable
internal fun GestureHint(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val StillSlide: State<Float> = mutableFloatStateOf(0f)
private val StillPulse: State<Float> = mutableFloatStateOf(1f)

@Composable
fun IncomingCallUiPreview(mode: Int, animated: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    val answer = MaterialTheme.callColors.answer
    val decline = MaterialTheme.callColors.decline

    val transition = if (animated) rememberInfiniteTransition(label = "previewAnim") else null
    val slideAnim by transition?.animateFloat(
        initialValue = 0f,
        targetValue = 14f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "slide"
    ) ?: StillSlide
    val pulseAnim by transition?.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    ) ?: StillPulse

    when (mode) {
        0 -> Box(
            modifier = Modifier
                .width(52.dp)
                .height(22.dp)
                .background(scheme.surfaceContainerHigh, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(slideAnim.dp.roundToPx(), 0) }
                    .size(20.dp)
                    .background(answer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Phone, contentDescription = null, tint = scheme.surface, modifier = Modifier.size(10.dp))
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp).align(Alignment.CenterEnd)
            )
        }
        1 -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.size(20.dp).background(decline, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.CallEnd, contentDescription = null, tint = scheme.surface, modifier = Modifier.size(11.dp))
            }
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { scaleX = pulseAnim; scaleY = pulseAnim }
                    .background(answer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Phone, contentDescription = null, tint = scheme.surface, modifier = Modifier.size(11.dp))
            }
        }
        2 -> Box(
            modifier = Modifier
                .width(52.dp)
                .height(20.dp)
                .background(scheme.surfaceContainerHigh, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(slideAnim.dp.roundToPx(), 0) }
                    .size(18.dp)
                    .background(scheme.primary, CircleShape)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp).align(Alignment.CenterEnd)
            )
        }
        else -> Column(
            modifier = Modifier
                .width(22.dp)
                .height(52.dp)
                .background(scheme.surfaceContainerHigh, RoundedCornerShape(11.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(Icons.Filled.ArrowUpward, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, (-slideAnim).dp.roundToPx()) }
                    .size(20.dp)
                    .background(answer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Phone, contentDescription = null, tint = scheme.surface, modifier = Modifier.size(10.dp))
            }
        }
    }
}

@Composable
fun AvatarShapePreview(shapeType: Int) = ShapePreview(aukAvatarShape(shapeType), Icons.Default.Person)

@Composable
fun SettingsIconShapePreview(shapeType: Int) =
    ShapePreview(settingsIconShape(shapeType) ?: MaterialTheme.shapes.medium, Icons.Default.Settings)

@Composable
private fun ShapePreview(shape: Shape, icon: ImageVector) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .background(scheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = scheme.onPrimaryContainer,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Three dots: all the theme's colour, or the hues the first sections of the settings take. */
@Composable
fun SettingsIconColorsPreview(mode: Int) {
    val themeColor = MaterialTheme.colorScheme.primary
    val dots = if (mode == PreferenceManager.SETTINGS_ICON_COLORS_SECTION) {
        listOf(SettingsPage.Interface, SettingsPage.Sound, SettingsPage.Calls).map { accentColorFromSeed(it.iconSeed) }
    } else {
        List(3) { themeColor }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        dots.forEach { Box(Modifier.size(14.dp).background(it, CircleShape)) }
    }
}

@Composable
fun CardRoundnessPreview(roundnessDp: Int) {
    val scheme = MaterialTheme.colorScheme
    val cornerRadius by animateDpAsState(
        targetValue = (roundnessDp / 3).coerceIn(2, 10).dp,
        label = "RoundnessPreview"
    )
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 26.dp)
            .background(scheme.surfaceContainerHighest, RoundedCornerShape(cornerRadius))
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(cornerRadius))
    )
}

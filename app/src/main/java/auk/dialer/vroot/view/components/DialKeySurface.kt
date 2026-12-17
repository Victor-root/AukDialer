package auk.dialer.vroot.view.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop

val DialKeyWidth = 96.dp
val DialKeyHeight = 64.dp
val DialKeyCompactHeight = 42.dp

/**
 * The look of a dialpad key, for the dialpad and for the keypad during a call: a rounded rectangle
 * that squeezes and tightens its corners while pressed, in the theme's container colour, or glass. [content]
 * is told whether the key is pressed, to colour its text. Touch handling is the caller's, through
 * [modifier] and [interactionSource]. A key narrower than [DialKeyWidth] is for a screen too narrow for
 * three of them.
 */
@Composable
fun DialKeySurface(
    interactionSource: MutableInteractionSource,
    compact: Boolean,
    modifier: Modifier = Modifier,
    width: Dp = DialKeyWidth,
    height: Dp = if (compact) DialKeyCompactHeight else DialKeyHeight,
    // Glass over it where the glass effect is on, as the call screen's buttons are.
    glassBackdrop: Backdrop? = null,
    content: @Composable (isPressed: Boolean) -> Unit
) {
    val isPressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 16.dp else 28.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "KeyCornerRadius"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "KeyScale"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val color = if (isPressed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(
        modifier = Modifier
            .size(width = width, height = height)
            .scale(scale)
            .glass(glassBackdrop, shape, color, if (isPressed) GlassColouredAlpha else GlassNeutralAlpha)
            .then(modifier),
        shape = shape,
        color = glassContainerColor(glassBackdrop, color)
    ) {
        content(isPressed)
    }
}

package auk.dialer.vroot.view.components

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.view.theme.AukDurations
import auk.dialer.vroot.view.theme.AukEasing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Opacity of the pressed state layer, as Material gives it. */
private const val PressedLayerAlpha = 0.10f

/**
 * The pressed look of a row drawn by the card around it, over the same area its selection fills:
 * from edge to edge, with the card's corners when the row is its first or last. The row then draws
 * no ripple of its own. [rowSpacing] is the space above and below the row, half of what parts it from
 * its neighbours: the row takes it within its own bounds, so that a press there counts too.
 */
@Stable
class RowPressHighlight internal constructor(
    private val scope: CoroutineScope,
    internal val view: View,
    internal val rowSpacing: Dp
) {
    internal var container: LayoutCoordinates? = null
    internal var rowBounds by mutableStateOf<Rect?>(null)
        private set
    internal val alpha = Animatable(0f)
    private var job: Job? = null

    internal fun press(row: LayoutCoordinates?) {
        val card = container
        rowBounds = if (row != null && card != null && row.isAttached && card.isAttached) {
            card.localBoundingBoxOf(row, clipBounds = false)
        } else {
            null
        }
        job?.cancel()
        job = scope.launch { alpha.animateTo(1f, tween(AukDurations.Short4, easing = AukEasing.Standard)) }
    }

    /** Lets the press show in full first: a quick tap would otherwise barely light up. */
    internal fun release() {
        val pressing = job
        job = scope.launch {
            pressing?.join()
            alpha.animateTo(0f, tween(AukDurations.Medium2, easing = AukEasing.Standard))
        }
    }
}

internal val LocalRowPressHighlight = staticCompositionLocalOf<RowPressHighlight?> { null }

@Composable
internal fun rememberRowPressHighlight(rowSpacing: Dp = 0.dp): RowPressHighlight {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    return remember(scope, view, rowSpacing) { RowPressHighlight(scope, view, rowSpacing) }
}

/**
 * The card's highlight for a row composed here, or null where the row draws its own: outside a
 * card, or in a dialog or menu opened from one, which is another window.
 */
@Composable
internal fun currentRowPressHighlight(): RowPressHighlight? =
    LocalRowPressHighlight.current?.takeIf { it.view === LocalView.current }

/**
 * Forwards the presses of a row to [highlight]; the returned modifier, set on the row, tells it
 * where the row is.
 */
@Composable
internal fun rowPressForwarder(highlight: RowPressHighlight, interactionSource: InteractionSource): Modifier {
    // Not state: where the row sits is only read on a press, never drawn.
    val row = remember { arrayOfNulls<LayoutCoordinates>(1) }
    LaunchedEffect(highlight, interactionSource) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> highlight.press(row[0])
                is PressInteraction.Release, is PressInteraction.Cancel -> highlight.release()
            }
        }
    }
    return Modifier.onPlaced { row[0] = it }
}

@Composable
internal fun rowPressedColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = PressedLayerAlpha)

/** The whole area as pressed, within [shape]: a card segment, which holds a single row. */
internal fun Modifier.rowPressHighlight(highlight: RowPressHighlight, color: Color, shape: Shape): Modifier =
    drawBehind {
        val alpha = highlight.alpha.value
        if (alpha > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), color, alpha = alpha)
    }

/**
 * The pressed row's band across a whole card: from edge to edge, halfway into the space to its
 * neighbours, and to the card's own edge for a row at its top or bottom. Drawn under the card's
 * padding, [verticalPadding] and [spacing] being those of its content.
 */
internal fun Modifier.cardRowPressHighlight(
    highlight: RowPressHighlight,
    color: Color,
    verticalPadding: Float,
    spacing: Float
): Modifier = onPlaced { highlight.container = it }
    .drawBehind {
        val alpha = highlight.alpha.value
        val row = highlight.rowBounds ?: return@drawBehind
        if (alpha > 0f) drawBand(row, color, alpha, verticalPadding, spacing)
    }

private fun DrawScope.drawBand(row: Rect, color: Color, alpha: Float, verticalPadding: Float, spacing: Float) {
    // A pixel of slack: the row's bounds are measured, the padding converted from dp.
    val slack = 1f
    val top = if (row.top <= verticalPadding + slack) 0f else row.top - spacing / 2
    val bottom = if (row.bottom >= size.height - verticalPadding - slack) size.height else row.bottom + spacing / 2
    drawRect(color, topLeft = Offset(0f, top), size = Size(size.width, bottom - top), alpha = alpha)
}

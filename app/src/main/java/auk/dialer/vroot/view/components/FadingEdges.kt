package auk.dialer.vroot.view.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * Fades what scrolls with [scroll] out over [length] where it is cut, on each side that has more,
 * rather than slicing through what it shows. Read while drawing, so scrolling only redraws it.
 */
internal fun Modifier.fadingEdges(
    scroll: ScrollState,
    length: Dp,
    orientation: Orientation = Orientation.Vertical
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val horizontal = orientation == Orientation.Horizontal
        val extent = if (horizontal) size.width else size.height
        val fade = length.toPx()
        fun fadeOut(edge: Float, inner: Float) {
            val colors = listOf(Color.Transparent, Color.Black)
            val start = minOf(edge, inner)
            drawRect(
                brush = if (horizontal) Brush.horizontalGradient(colors, edge, inner) else Brush.verticalGradient(colors, edge, inner),
                topLeft = if (horizontal) Offset(start, 0f) else Offset(0f, start),
                size = if (horizontal) Size(fade, size.height) else Size(size.width, fade),
                blendMode = BlendMode.DstIn
            )
        }
        // The scroll counts from the reading side, the drawing from the left.
        val reversed = horizontal && layoutDirection == LayoutDirection.Rtl
        if (if (reversed) scroll.canScrollForward else scroll.canScrollBackward) fadeOut(0f, fade)
        if (if (reversed) scroll.canScrollBackward else scroll.canScrollForward) fadeOut(extent, extent - fade)
    }

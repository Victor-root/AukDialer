package auk.dialer.vroot.view.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.view.theme.LocalEdgeToEdge
import auk.dialer.vroot.view.theme.LocalHeaderColor
import auk.dialer.vroot.view.theme.LocalOnHeaderColor
import auk.dialer.vroot.view.theme.LocalPlainBars
import com.kyant.backdrop.Backdrop

/** Set for what a [GlassHeader] holds: the glass is its surface, and it paints none of its own. */
val LocalInGlassHeader = staticCompositionLocalOf { false }

private val GlassHeaderShape = RoundedCornerShape(32.dp)
private const val StatusBarScrimAlpha = 0.9f

// Stronger than the bottom bar's: a line of the list passing behind the title would mix with it.
private const val HeaderTintAlpha = 0.65f
private val HeaderBlur = 8.dp

/**
 * A screen's header as the bottom bar's counterpart: a glass panel floating under the status bar,
 * over the content seen through [backdrop]. [content] is the header as it is without glass, drawn in
 * the screen's own colours rather than the header's.
 *
 * Behind the status bar, the header-coloured band it keeps while edge to edge is off; with it on, the
 * screen's background fading out downwards, so the bar's icons stay readable over what scrolls by.
 */
@Composable
fun GlassHeader(backdrop: Backdrop, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth()) {
        if (LocalEdgeToEdge.current) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(colors.background.copy(alpha = StatusBarScrimAlpha), colors.background.copy(alpha = 0f))
                        )
                    )
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(LocalHeaderColor.current)
            )
        }
        Box(
            Modifier
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                .fillMaxWidth()
                .glass(backdrop, GlassHeaderShape, colors.surfaceContainer, HeaderTintAlpha, HeaderBlur)
                .clip(GlassHeaderShape)
                // Keeps a touch on the panel itself from reaching the list under it.
                .pointerInput(Unit) {}
        ) {
            CompositionLocalProvider(
                LocalInGlassHeader provides true,
                LocalHeaderColor provides Color.Transparent,
                LocalOnHeaderColor provides colors.onSurface,
                LocalContentColor provides colors.onSurface,
                LocalPlainBars provides true,
                content = content
            )
        }
    }
}

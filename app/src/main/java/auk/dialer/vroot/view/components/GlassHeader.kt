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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.theme.readableOn
import auk.dialer.vroot.view.theme.LocalEdgeToEdge
import auk.dialer.vroot.view.theme.LocalHeaderColor
import auk.dialer.vroot.view.theme.LocalBarBandColor
import auk.dialer.vroot.view.theme.LocalOnHeaderColor
import auk.dialer.vroot.view.theme.LocalPlainBars
import com.kyant.backdrop.Backdrop
import kotlin.math.roundToInt
import org.koin.compose.koinInject

/** Set for what a [GlassHeader] holds: the glass is its surface, and it paints none of its own. */
val LocalInGlassHeader = staticCompositionLocalOf { false }

private val GlassHeaderShape = RoundedCornerShape(32.dp)
// The lens effect needs a corner-based shape even for a flush rectangle.
private val FlushGlassHeaderShape = RoundedCornerShape(0.dp)
private const val StatusBarScrimAlpha = 0.9f

/**
 * A screen's header as the bottom bar's counterpart: a glass panel floating under the status bar,
 * over the content seen through [backdrop], as wide as the cards under it: [sideMargin]. [content] is
 * the header as it is without glass, drawn in the screen's own colours rather than the header's.
 *
 * Behind the status bar alone, the header-coloured band it keeps while edge to edge is off; with it on,
 * the screen's background fading out downwards, so the bar's icons stay readable over what scrolls by.
 * The panel alone slides away with [scrollState], where one is given: see [GlassHeaderScrollConnection].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassHeader(
    backdrop: Backdrop?,
    sideMargin: Dp,
    scrollState: TopAppBarState? = null,
    flush: Boolean = false,
    plainStatus: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = if (flush) FlushGlassHeaderShape else GlassHeaderShape
    val colors = MaterialTheme.colorScheme
    val tint = if (flush && backdrop == null) colors.background else glassBarTint()
    val ink = if (backdrop == null) readableOn(tint) else colors.onSurface
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .then(if (scrollState != null) Modifier.slidingAway(scrollState) else Modifier)
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .then(if (flush) Modifier else Modifier.padding(horizontal = sideMargin, vertical = 8.dp))
                .fillMaxWidth()
                .then(
                    if (backdrop == null) Modifier.background(tint, shape)
                    else Modifier.glass(backdrop, shape, tint, GlassNeutralAlpha, rim = !flush)
                )
                .clip(shape)
                // Keeps a touch on the panel itself from reaching the list under it.
                .pointerInput(Unit) {}
        ) {
            CompositionLocalProvider(
                LocalInGlassHeader provides true,
                LocalHeaderColor provides Color.Transparent,
                LocalOnHeaderColor provides ink,
                LocalContentColor provides ink,
                LocalPlainBars provides (backdrop != null || flush || LocalPlainBars.current),
                content = content
            )
        }
        // Over the panel, which slides away behind it.
        if (plainStatus) {
            StatusBarBand(colors.background)
        } else if (LocalEdgeToEdge.current) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(
                        Brush.verticalGradient(
                            listOf(colors.background.copy(alpha = StatusBarScrimAlpha), colors.background.copy(alpha = 0f))
                        )
                    )
            )
        } else {
            StatusBarBand()
        }
    }
}

/** The fixed colour behind the status bar, even while the header slides away. */
@Composable
fun StatusBarBand(color: Color = LocalBarBandColor.current) {
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(color)
    )
}

/** Whether the headers slide away as a list scrolls, from the settings. */
@Composable
fun rememberHeaderHidesOnScroll(): Boolean {
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()
    return remember(settingsState) { prefs.hidesHeaderOnScroll() }
}

/** Moves the panel off the top by the state's offset, the room it takes in the screen unchanged. */
@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.slidingAway(state: TopAppBarState): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    state.heightOffsetLimit = -placeable.height.toFloat()
    layout(placeable.width, placeable.height) {
        placeable.place(0, state.heightOffset.roundToInt())
    }
}

/**
 * Slides a glass header with the list that scrolls behind it, by as much as the list itself moved:
 * the usual behaviour keeps the first stretch of a scroll for the header, which would hold still a
 * list that does not move with it. Let go halfway, the header settles as the usual one does.
 */
@OptIn(ExperimentalMaterial3Api::class)
class GlassHeaderScrollConnection(private val behavior: TopAppBarScrollBehavior) : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        behavior.state.heightOffset += consumed.y
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        behavior.nestedScrollConnection.onPostFling(Velocity.Zero, Velocity.Zero)
        return Velocity.Zero
    }
}

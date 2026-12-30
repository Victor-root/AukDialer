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
import androidx.compose.ui.platform.LocalDensity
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
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.roundToInt
import org.koin.compose.koinInject

/** Set for what a [GlassHeader] holds: the glass is its surface, and it paints none of its own. */
val LocalInGlassHeader = staticCompositionLocalOf { false }

private val GlassHeaderShape = RoundedCornerShape(32.dp)
private const val StatusBarScrimAlpha = 0.9f
private val ShadowReach = 24.dp

/**
 * Float the panel above the list, solid when [backdrop] is null. Only the panel slides away.
 * Compact styles keep the page colour behind the status icons. The others keep a band there or, with
 * edge to edge, a scrim, which an [attached] panel of glass covers: it goes up to the top of the
 * screen. [held], from 0 to 1, brings back a panel that has slid away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassHeader(
    backdrop: Backdrop?,
    sideMargin: Dp,
    attached: Boolean,
    scrollState: TopAppBarState? = null,
    flush: Boolean = false,
    plainStatus: Boolean = false,
    held: () -> Float = { 0f },
    content: @Composable () -> Unit
) {
    val square = attached || flush
    val shape = if (square) SquareGlassShape else GlassHeaderShape
    val edgeToEdge = LocalEdgeToEdge.current
    val colors = MaterialTheme.colorScheme
    val glass = glassBarColors()
    val tint = if (flush && backdrop == null) colors.background else glass.tint
    val ink = if (backdrop == null) readableOn(tint) else glass.ink
    val clearOfStatus = Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
    val behindStatus = attached && edgeToEdge
    val shadowReach = with(LocalDensity.current) { ShadowReach.toPx() }
    Box(Modifier.fillMaxWidth()) {
        if (behindStatus) StatusBarScrim()
        Box(
            Modifier
                .then(if (scrollState != null) Modifier.slidingAway(scrollState, held) else Modifier)
                .then(if (behindStatus) Modifier else clearOfStatus)
                .then(if (square) Modifier else Modifier.padding(horizontal = sideMargin, vertical = 8.dp))
                .fillMaxWidth()
                .then(if (square) Modifier else Modifier.floatingShadow(backdrop, shape))
                .then(if (attached) Modifier else Modifier.glassOr(backdrop, shape, tint, glass.tintAlpha, rim = !flush))
                // The shadow of the attached glass falls out of it.
                .then(if (attached) Modifier else Modifier.clip(shape))
                // Keeps a touch on the panel itself from reaching the list under it.
                .pointerInput(Unit) {}
        ) {
            if (attached && backdrop != null) {
                AttachedGlass(backdrop, atTop = true, shadow = remember(scrollState, held, shadowReach) {
                    { Shadow.Default.copy(alpha = scrollState?.shadowOf(held(), shadowReach) ?: 1f) }
                })
            }
            CompositionLocalProvider(
                LocalInGlassHeader provides true,
                // Solid, the bar has a colour of its own, which its selected filter is written in.
                LocalHeaderColor provides if (backdrop == null) tint else Color.Transparent,
                LocalOnHeaderColor provides ink,
                LocalContentColor provides ink,
                LocalPlainBars provides (if (backdrop != null) glass.plain else flush || LocalPlainBars.current)
            ) {
                Box(if (behindStatus) clearOfStatus else Modifier) { content() }
            }
        }
        // Over the panel, which slides away behind it.
        if (plainStatus) {
            StatusBarBand(colors.background)
        } else if (!edgeToEdge) {
            StatusBarBand()
        } else if (!behindStatus) {
            StatusBarScrim()
        }
    }
}

/** The shadow of an attached panel goes with the last of it, rather than stay over the list from outside the screen. */
@OptIn(ExperimentalMaterial3Api::class)
private fun TopAppBarState.shadowOf(held: Float, reach: Float): Float =
    ((heightOffset * (1f - held) - heightOffsetLimit) / reach).coerceIn(0f, 1f)

/** Keeps the status icons readable over what scrolls behind them. */
@Composable
private fun StatusBarScrim() {
    val color = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = StatusBarScrimAlpha), color.copy(alpha = 0f))))
    )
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

/** Whether the header is set against the top of the screen, from the settings. */
@Composable
fun rememberHeaderAttached(): Boolean {
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()
    return remember(settingsState) { prefs.topBarStyle() == PreferenceManager.TOP_BAR_ATTACHED }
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
private fun Modifier.slidingAway(state: TopAppBarState, held: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    state.heightOffsetLimit = -placeable.height.toFloat()
    layout(placeable.width, placeable.height) {
        placeable.place(0, (state.heightOffset * (1f - held())).roundToInt())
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

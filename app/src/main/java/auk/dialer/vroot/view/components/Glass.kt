package auk.dialer.vroot.view.components

import com.kyant.backdrop.backdrops.LayerBackdrop
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.foundation.background
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.theme.LocalAccentBarColor
import auk.dialer.vroot.view.theme.LocalBarAccent
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import org.koin.compose.koinInject

/**
 * What the glass elements below this point see through: the layer recorded behind them. Null where
 * the glass effect is off, or where nothing is recorded behind, and the elements are then solid.
 */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * The whole screen as it is drawn, for what comes over all of it in a window of its own, such as the
 * sort sheets. Null where the glass effect is off. Never for what is drawn in the screen itself, which
 * would then draw itself without end.
 */
val LocalScreenBackdrop = staticCompositionLocalOf<ScreenBackdrop?> { null }

/**
 * The screen recorded for what comes over it, and only while something does: recording the whole
 * screen costs every frame, which a screen nobody looks through has no use for.
 */
@Stable
class ScreenBackdrop(val backdrop: LayerBackdrop) {
    var users by mutableIntStateOf(0)
        private set

    /** Records the screen while the caller is shown, and gives what it looks through. */
    @Composable
    fun use(): Backdrop {
        DisposableEffect(this) {
            users++
            onDispose { users-- }
        }
        return backdrop
    }
}

/** The screen's own backdrop where the glass effect is on, for [LocalScreenBackdrop]. */
@Composable
fun rememberScreenBackdrop(enabled: Boolean): ScreenBackdrop? {
    val backdrop = rememberLayerBackdrop()
    return remember(backdrop, enabled) { if (enabled) ScreenBackdrop(backdrop) else null }
}

/** On the screen itself: records it into [screen] while something uses it. */
fun Modifier.screenBackdrop(screen: ScreenBackdrop?, background: Color): Modifier =
    if (screen == null || screen.users == 0) this else layerBackdrop(screen.backdrop).background(background)

/** How much of its tint a glass element keeps: a coloured one needs enough to carry its content. */
const val GlassNeutralAlpha = 0.55f
const val GlassColouredAlpha = 0.8f
private val GlassBlur = 2.dp

/** Blur for the panels that hold rows of text, a sheet or the side menu, so the list behind does not mix with them. */
val GlassPanelBlur = 12.dp
const val GlassPanelAlpha = 0.7f
private val MaxRefractionHeight = 12.dp
private val MaxRefractionAmount = 24.dp

/** Whether the glass effect is on in the settings. */
@Composable
fun rememberGlassEnabled(): Boolean {
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()
    return remember(settingsState) { prefs.getBoolean(PreferenceManager.KEY_GLASS_EFFECT, false) }
}

/**
 * Draws this element as glass over [backdrop], tinted by [tint]: the content behind it blurred and
 * bent at its edge. Without a backdrop the element is left as it is.
 */
fun Modifier.glass(
    backdrop: Backdrop?,
    shape: Shape,
    tint: Color,
    tintAlpha: Float = GlassColouredAlpha,
    blurRadius: Dp = GlassBlur
): Modifier = if (backdrop == null) {
    this
} else {
    drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blurRadius.toPx())
            // A small element bends over a shorter edge than a bar does.
            val height = minOf(MaxRefractionHeight.toPx(), size.minDimension / 4f)
            val amount = minOf(MaxRefractionAmount.toPx(), size.minDimension / 2f)
            lens(height, amount)
        },
        onDrawSurface = { drawRect(tint.copy(alpha = tintAlpha)) }
    )
}

/** The tint of the header's and the bottom bar's glass: the surface with the accent the settings give it. */
@Composable
fun glassBarTint(): Color =
    lerp(MaterialTheme.colorScheme.surfaceContainer, LocalAccentBarColor.current, LocalBarAccent.current)

/** Glass over [backdrop] where there is one, and [color] filling [shape] where there is not. */
fun Modifier.glassOr(
    backdrop: Backdrop?,
    shape: Shape,
    color: Color,
    tintAlpha: Float = GlassColouredAlpha
): Modifier = if (backdrop == null) background(color, shape) else glass(backdrop, shape, color, tintAlpha)

/** The container colour a glass element's own surface takes: none, the glass carries the tint. */
fun glassContainerColor(backdrop: Backdrop?, color: Color): Color =
    if (backdrop == null) color else Color.Transparent

/** A floating action button that is glass where the effect is on, and the usual flat one elsewhere. */
@Composable
fun AukFloatingActionButton(
    onClick: () -> Unit,
    shape: Shape,
    containerColor: Color,
    contentColor: Color,
    content: @Composable () -> Unit
) {
    val backdrop = LocalGlassBackdrop.current
    FloatingActionButton(
        onClick = onClick,
        modifier = Modifier.glass(backdrop, shape, containerColor),
        containerColor = glassContainerColor(backdrop, containerColor),
        contentColor = contentColor,
        shape = shape,
        elevation = FloatingActionButtonDefaults.elevation(0.dp),
        content = content
    )
}

/** What a page needs for glass buttons over its own content: see [rememberGlassPage]. */
class GlassPage(val backdrop: Backdrop?, val contentModifier: Modifier)

/**
 * For a page whose floating buttons are glass: they see the page's own content, [GlassPage.contentModifier]
 * on its body, and not a layer holding the buttons themselves, which would draw them without end.
 */
@Composable
fun rememberGlassPage(): GlassPage {
    val enabled = rememberGlassEnabled()
    val backdrop = rememberLayerBackdrop()
    return if (enabled) GlassPage(backdrop, Modifier.layerBackdrop(backdrop)) else GlassPage(null, Modifier)
}

/** The page's floating buttons, glass over its content where the effect is on. */
@Composable
fun GlassPage.Buttons(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop, content = content)
}

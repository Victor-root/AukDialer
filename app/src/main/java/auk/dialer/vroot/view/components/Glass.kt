package auk.dialer.vroot.view.components

import com.kyant.backdrop.backdrops.LayerBackdrop
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.foundation.background
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.util.lerp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.theme.LocalAccentBarColor
import auk.dialer.vroot.view.theme.LocalBarAccent
import auk.dialer.vroot.view.theme.areBarsPlain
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
private const val GlassAccentAlpha = 0.9f
private const val WhiteInkContrast = 3f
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
    return remember(settingsState) { prefs.hasGlassEffect() }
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
    blurRadius: Dp = GlassBlur,
    // Off for a glass that draws its own, on the edges that show: see [GlassPanelBackground].
    rim: Boolean = true,
    shadow: () -> Shadow? = DefaultShadow
): Modifier = if (backdrop == null) {
    this
} else {
    drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        highlight = if (rim) DefaultRim else NoRim,
        shadow = shadow,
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

private val DefaultRim: () -> Highlight? = { Highlight.Default }
private val NoRim: () -> Highlight? = { null }
private val DefaultShadow: () -> Shadow? = { Shadow.Default }

/** The side of a panel set against the screen's edges that shows: the side menu's end, the keypad's top. */
enum class GlassPanelEdge { Top, End }

private val PanelOverflow = 32.dp
// The lens effect needs a corner-based shape even for a rectangle.
internal val SquareGlassShape = RoundedCornerShape(0.dp)
private val PanelRimWidth = 0.5.dp
// As the rim the glass draws itself: half white, at the strength it has along a straight edge.
private val PanelRimColor = Color.White.copy(alpha = 0.35f)

/**
 * The glass of a panel set against the screen's edges, filling the panel, which clips it to [shape]:
 * it runs on past the screen's edges, so that it bends at, and its rim follows, the [open] side alone,
 * with that side's rounded corners. Its rim is drawn here: the glass's own would stop short of them.
 */
@Composable
fun BoxScope.GlassPanelBackground(
    backdrop: Backdrop,
    shape: RoundedCornerShape,
    tint: Color,
    open: GlassPanelEdge
) {
    Box(
        Modifier
            .matchParentSize()
            .overflowingScreen(top = open != GlassPanelEdge.Top, end = open != GlassPanelEdge.End)
            .glass(backdrop, shape, tint, GlassPanelAlpha, GlassPanelBlur, rim = false)
    )
    Box(
        Modifier
            .matchParentSize()
            .drawBehind {
                val rtl = layoutDirection == LayoutDirection.Rtl
                // Laid out left to right, then turned round for a right to left screen, where the end is on the left.
                val outline = shape.createOutline(size, LayoutDirection.Ltr, this) as? Outline.Rounded ?: return@drawBehind
                val rim = panelRim(outline.roundRect, open, PanelRimWidth.toPx())
                withTransform({ if (rtl) scale(-1f, 1f) }) {
                    drawPath(rim, PanelRimColor, style = Stroke(PanelRimWidth.toPx()), blendMode = BlendMode.Plus)
                }
            }
    )
}

/**
 * For an element over glass already, such as a key of the dialpad's glass keypad: a tint the glass
 * under it shows through, with the rim a glass element catches the light on. An effect of its own per
 * element, sampling what is behind, cost a slow phone a frame in two while the keypad moved.
 */
fun Modifier.overGlass(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val stroke = Stroke(PanelRimWidth.toPx())
    onDrawWithContent {
        drawContent()
        drawOutline(outline, PanelRimColor, style = stroke, blendMode = BlendMode.Plus)
    }
}

/** A tint for an element over glass already: see [overGlass]. */
fun overGlassTint(color: Color, coloured: Boolean = false): Color =
    color.copy(alpha = if (coloured) GlassColouredAlpha else GlassNeutralAlpha)

/** The [open] side of [rect] and its two corners, drawn [width] wide just inside it. */
private fun panelRim(rect: RoundRect, open: GlassPanelEdge, width: Float): Path {
    val inset = width / 2f
    val w = rect.width
    val h = rect.height
    fun corner(left: Float, top: Float, radius: Float) =
        Rect(left + inset, top + inset, left + 2 * radius - inset, top + 2 * radius - inset)
    return Path().apply {
        when (open) {
            GlassPanelEdge.Top -> {
                val start = rect.topLeftCornerRadius.x
                val end = rect.topRightCornerRadius.x
                arcTo(corner(0f, 0f, start), 180f, 90f, forceMoveTo = true)
                lineTo(w - end, inset)
                arcTo(corner(w - 2 * end, 0f, end), 270f, 90f, forceMoveTo = false)
            }
            GlassPanelEdge.End -> {
                val top = rect.topRightCornerRadius.x
                val bottom = rect.bottomRightCornerRadius.x
                arcTo(corner(w - 2 * top, 0f, top), 270f, 90f, forceMoveTo = true)
                lineTo(w - inset, h - bottom)
                arcTo(corner(w - 2 * bottom, h - 2 * bottom, bottom), 0f, 90f, forceMoveTo = false)
            }
        }
    }
}

/** Lays the content out larger by [PanelOverflow] past the screen's edges: every side but the one told not to. */
private fun Modifier.overflowingScreen(top: Boolean = true, bottom: Boolean = true, end: Boolean = true): Modifier = layout { measurable, constraints ->
    val edge = PanelOverflow.roundToPx()
    val wider = if (end) 2 * edge else edge
    val taller = if (top && bottom) 2 * edge else edge
    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth + wider, constraints.maxHeight + taller))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.placeRelative(-edge, if (top) -edge else 0)
    }
}

/**
 * The glass of a bar set against the screen's edges, the header or the bottom bar: that of the
 * floating ones, which runs on past the screen's edges so that only the side towards the list shows.
 */
@Composable
fun BoxScope.AttachedGlass(backdrop: Backdrop, atTop: Boolean, shadow: () -> Shadow? = DefaultShadow) {
    // The blur thins out at the screen's edges, past which there is nothing: the rows under it showed there.
    Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background))
    val colors = glassBarColors()
    Box(
        Modifier
            .matchParentSize()
            // Its shadow falls on the list, and nothing shows beside a screen that slides in or out.
            .drawWithContent {
                clipRect(top = -size.height, bottom = 2 * size.height) { this@drawWithContent.drawContent() }
            }
            .overflowingScreen(top = atTop, bottom = !atTop)
            .glass(backdrop, SquareGlassShape, colors.tint, colors.tintAlpha, shadow = shadow)
    )
}

/**
 * The glass of the header and the bottom bar, from the accent the settings give them: its [tint], more
 * of it the more accent there is, and its [look] over the screen's bare background, for the bands that
 * stand for it behind the system bars. [ink] reads on it, and the usual colours do where it is [plain].
 */
@Immutable
class GlassBarColors(val tint: Color, val tintAlpha: Float, val look: Color, val ink: Color, val plain: Boolean)

fun glassBarColors(scheme: ColorScheme, accent: Color, accentAmount: Float): GlassBarColors {
    val tint = lerp(scheme.surfaceContainer, accent, accentAmount)
    val alpha = lerp(GlassNeutralAlpha, GlassAccentAlpha, accentAmount)
    val look = tint.copy(alpha = alpha).compositeOver(scheme.background)
    // White as soon as it reads: on a coloured glass, black would be mistaken for what is behind.
    val white = (1.05f / (look.luminance() + 0.05f)) >= WhiteInkContrast
    return GlassBarColors(tint, alpha, look, if (white) Color.White else Color.Black, areBarsPlain(accentAmount, white))
}

@Composable
fun glassBarColors(): GlassBarColors {
    val scheme = MaterialTheme.colorScheme
    val accent = LocalAccentBarColor.current
    val amount = LocalBarAccent.current
    return remember(scheme, accent, amount) { glassBarColors(scheme, accent, amount) }
}

/** Glass over [backdrop] where there is one, and [color] filling [shape] where there is not. */
fun Modifier.glassOr(
    backdrop: Backdrop?,
    shape: Shape,
    color: Color,
    tintAlpha: Float = GlassColouredAlpha,
    rim: Boolean = true
): Modifier = if (backdrop == null) background(color, shape) else glass(backdrop, shape, color, tintAlpha, rim = rim)

/** The shadow that lifts a solid bar off a list of about its colour. Glass has its own. */
fun Modifier.floatingShadow(backdrop: Backdrop?, shape: Shape): Modifier =
    if (backdrop == null) shadow(AukElevation.Floating, shape) else this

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

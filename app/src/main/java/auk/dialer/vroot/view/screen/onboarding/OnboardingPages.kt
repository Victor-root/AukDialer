package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * One page of the welcome screen. Made ready ahead of being shown, it comes together a [Piece] per
 * frame: a page holds a whole miniature screen, far more than one frame can build on a slow phone.
 */
@Stable
internal class OnboardingPageState(val index: Int, locals: CompositionLocalContext, isFirstShown: Boolean = false) {
    val scroll = ScrollState(0)

    /** Where the page stands: 0 shown, -1 gone the way of those before it, 1 waiting with those after. */
    val place = Animatable(0f)

    private var pieces = 0
    private var piecesIn by mutableIntStateOf(if (isFirstShown) Int.MAX_VALUE else 0)

    var isCurrent by mutableStateOf(isFirstShown)

    /** All there and drawn once, so that showing it only has to move it. */
    var isReady by mutableStateOf(isFirstShown)
        private set

    val isVisible by derivedStateOf { isCurrent || abs(place.value) < 1f }

    /** Whether what moves on the page is to run: when seen, and while it is drawn ahead. */
    val isLive by derivedStateOf { isVisible || !isReady }

    /** What the page is drawn with, colours first: left as it was while unseen, a change of colour then only costs the page in front. */
    var locals by mutableStateOf(locals)

    fun addPiece(): Int = pieces++

    /** Shown before it is ready, a page has its layout at once and only the [detail] in it to come. */
    fun isIn(piece: Int, detail: Boolean): Boolean = piece < piecesIn || (!detail && isVisible)

    suspend fun assemble(awaitQuiet: suspend () -> Unit) {
        if (isReady) return
        // A piece may hold others, only counted once it is in. All are when the user went on before the end.
        while (piecesIn < Int.MAX_VALUE) {
            if (!isVisible) awaitQuiet()
            withFrameNanos {}
            piecesIn++
            withFrameNanos {}
            if (piecesIn >= pieces) piecesIn = Int.MAX_VALUE
        }
        // What moves is drawn otherwise once it has left its place, which the phone prepares for as well.
        delay(DrawnAheadMs)
        isReady = true
    }
}

private val LocalOnboardingPage = staticCompositionLocalOf<OnboardingPageState?> { null }

/** A part of a page built in a frame of its own when the page is made ready ahead. */
@Composable
internal fun Piece(detail: Boolean = false, content: @Composable () -> Unit) {
    val page = LocalOnboardingPage.current
    if (page == null) {
        content()
        return
    }
    val piece = remember(page) { page.addPiece() }
    val isIn by remember(page, piece, detail) { derivedStateOf { page.isIn(piece, detail) } }
    if (isIn) content()
}

/** Whether what never stops moving on the page is to move: not while it waits unseen, drawn for nobody. */
@Composable
internal fun isPageLive(): Boolean = LocalOnboardingPage.current?.isLive != false

/**
 * The page [current] of [count], sliding the way the user goes. The pages next to it are made ready
 * while it is read, so that going on or back starts moving at once.
 */
@Composable
internal fun OnboardingPages(
    current: Int,
    count: Int,
    modifier: Modifier = Modifier,
    page: @Composable (index: Int, scroll: ScrollState) -> Unit
) {
    val locals = currentCompositionLocalContext
    val latestLocals by rememberUpdatedState(locals)
    val pages = remember { mutableStateListOf(OnboardingPageState(current, locals, isFirstShown = true)) }
    val moves = rememberCoroutineScope()

    fun pageAt(index: Int) = pages.firstOrNull { it.index == index }

    LaunchedEffect(current) {
        val shown = pageAt(current) ?: OnboardingPageState(current, latestLocals).also {
            val from = pages.first { page -> page.isCurrent }.index
            it.place.snapTo(if (current > from) 1f else -1f)
            pages += it
        }
        pages.forEach { it.isCurrent = it === shown }
        val slides = pages.map { moves.launch { it.place.animateTo((it.index - current).coerceIn(-1, 1).toFloat(), PageSlide) } }
        shown.assemble {}
        slides.joinAll()
        delay(AfterSlideMs)

        pages.removeAll { abs(it.index - current) > 1 }
        pages.forEach { if (it !== shown) it.scroll.scrollTo(0) }
        for (index in listOf(current + 1, current - 1)) {
            if (index !in 0 until count) continue
            val next = pageAt(index) ?: OnboardingPageState(index, latestLocals).also {
                it.place.snapTo((index - current).toFloat())
                pages += it
            }
            next.assemble { snapshotFlow { shown.scroll.isScrollInProgress }.first { !it } }
        }
    }

    LaunchedEffect(locals) {
        delay(LocalsSettleMs)
        // Pages come and go in between frames.
        pages.toList().forEach {
            it.locals = locals
            withFrameNanos {}
        }
    }

    Box(modifier) {
        pages.forEach { state ->
            key(state.index) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (state.isCurrent) 1f else 0f)
                        .graphicsLayer {
                            translationX = state.place.value * size.width * SlideShare
                            // Faint rather than unseen until it is ready: drawing it once is part of that.
                            alpha = (1f - abs(state.place.value)).coerceAtLeast(if (state.isReady) 0f else FaintAlpha)
                        }
                        // Takes the touches that fall between its controls, which would go to the page under it.
                        .pointerInput(Unit) {}
                        .then(if (state.isCurrent) Modifier else Modifier.outOfReach())
                ) {
                    CompositionLocalProvider(if (state.isVisible) locals else state.locals) {
                        CompositionLocalProvider(LocalOnboardingPage provides state) { page(state.index, state.scroll) }
                    }
                }
            }
        }
    }
}

/** Neither read out nor reached with a keyboard. */
private fun Modifier.outOfReach(): Modifier = this
    .clearAndSetSemantics {}
    .focusProperties { onEnter = { cancelFocusChange() } }
    .focusGroup()

private val PageSlide = spring<Float>(stiffness = Spring.StiffnessMediumLow)
private const val SlideShare = 0.25f

/** Lets what a tap set off, the button's ripple and the dashes, end before anything else is built. */
private const val AfterSlideMs = 150L

/** Lets the page in front end showing a change, a swatch taking its shape, before those unseen follow. */
private const val LocalsSettleMs = 700L

/** How long a page is drawn ahead once all there. */
private const val DrawnAheadMs = 300L

/** The least that still has the page drawn. */
private const val FaintAlpha = 1f / 255f

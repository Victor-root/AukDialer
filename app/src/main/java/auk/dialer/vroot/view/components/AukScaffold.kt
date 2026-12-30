package auk.dialer.vroot.view.components

import androidx.compose.animation.core.animateFloatAsState
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import auk.dialer.vroot.view.theme.LocalContentBehindHeader
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.view.theme.LocalCollapsingHeader
import auk.dialer.vroot.view.theme.LocalEdgeToEdge
import auk.dialer.vroot.view.theme.LocalStatusBarBackground
import auk.dialer.vroot.view.theme.aukCollapsingHeader
import auk.dialer.vroot.view.theme.aukSampleStatusBarContent
import auk.dialer.vroot.view.theme.rememberStatusBarSampler

/**
 * The Scaffold of a screen under an accent header, which behaves as the main screen's does: where the
 * settings have it hide, the header slides away as the content scrolls up and comes back as it scrolls
 * down, and a scroll to top button brings it back with the list. With edge to edge on, the status bar
 * icons keep readable over what then shows behind them; off, the header-coloured band stays there.
 * [collapsing] off keeps a header still, for content hosted under another screen's collapsing header.
 * [headerHeld] brings a collapsed one back over the content for as long as it is needed, as the
 * actions on a selection are.
 *
 * With glass or a compact style, the header is a [GlassHeader], and the content runs on behind it:
 * see [LocalContentBehindHeader]. The header and the floating
 * button look through [glassBackdrop], which the content then records itself, or through the whole
 * content recorded here when none is given. [glassHeaderMargin] is the one the content's cards have.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AukScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    scrollBehavior: TopAppBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(),
    collapsing: Boolean = true,
    headerHeld: Boolean = false,
    glassBackdrop: LayerBackdrop? = null,
    glassHeaderMargin: Dp = 16.dp,
    // The look of the icon tiles of a settings page; null elsewhere.
    settingsIconStyle: SettingsIconStyle? = null,
    compactHeader: Boolean = false,
    flushGlassHeader: Boolean = false,
    content: @Composable (PaddingValues) -> Unit
) {
    // A header hosted by another screen is that screen's to draw.
    val glass = (collapsing || compactHeader) && rememberGlassEnabled()
    val overlayHeader = glass || compactHeader
    val attachedGlass = rememberHeaderAttached() && !compactHeader
    val ownBackdrop = rememberLayerBackdrop()
    val backdrop = glassBackdrop ?: ownBackdrop
    val collapses = collapsing && rememberHeaderHidesOnScroll()
    val edgeToEdge = LocalEdgeToEdge.current
    val samplesStatusBar = collapses && edgeToEdge && !overlayHeader
    val statusBarSampler = rememberStatusBarSampler(scrollBehavior, enabled = samplesStatusBar && !headerHeld)
    // Attached glass covers the status bar, whose icons read on it: until it has left.
    val statusBarBackground = LocalStatusBarBackground.current
    val background = MaterialTheme.colorScheme.background
    val statusBarHeight = WindowInsets.statusBars.getTop(LocalDensity.current)
    val uncovers = glass && attachedGlass && edgeToEdge && collapses && !headerHeld
    val isUncovered by remember(scrollBehavior, statusBarHeight, uncovers) {
        derivedStateOf { uncovers && scrollBehavior.state.run { heightOffset - heightOffsetLimit } < statusBarHeight / 2f }
    }
    if (isUncovered) DisposableEffect(statusBarBackground, background) {
        statusBarBackground.value = background
        onDispose { statusBarBackground.value = null }
    }
    val held = animateFloatAsState(if (headerHeld) 1f else 0f, label = "HeaderHeld")
    val glassHeaderConnection = remember(scrollBehavior) { GlassHeaderScrollConnection(scrollBehavior) }

    CompositionLocalProvider(
        LocalCollapsingHeader provides scrollBehavior.takeIf { collapses },
        LocalSettingsIconStyle provides settingsIconStyle
    ) {
        Scaffold(
            modifier = modifier
                .then(
                    when {
                        !collapses -> Modifier
                        overlayHeader -> Modifier.nestedScroll(glassHeaderConnection)
                        else -> Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                    }
                )
                .then(if (samplesStatusBar) Modifier.aukSampleStatusBarContent(statusBarSampler) else Modifier),
            topBar = {
                if (overlayHeader) {
                    GlassHeader(
                        backdrop.takeIf { glass }, glassHeaderMargin, attachedGlass, scrollBehavior.state.takeIf { collapses },
                        flush = flushGlassHeader, plainStatus = compactHeader, held = held::value, content = topBar
                    )
                } else if (!collapses) {
                    topBar()
                } else if (edgeToEdge) {
                    Box(Modifier.aukCollapsingHeader(scrollBehavior, held = held::value)) { topBar() }
                } else {
                    Box {
                        Box(Modifier.aukCollapsingHeader(scrollBehavior, keptHeight = statusBarHeight, held = held::value)) { topBar() }
                        StatusBarBand()
                    }
                }
            },
            bottomBar = bottomBar,
            snackbarHost = snackbarHost,
            floatingActionButton = {
                CompositionLocalProvider(
                    LocalGlassBackdrop provides backdrop.takeIf { glass },
                    content = floatingActionButton
                )
            },
            contentWindowInsets = contentWindowInsets
        ) { padding ->
            if (!overlayHeader) {
                content(padding)
                return@Scaffold
            }
            CompositionLocalProvider(
                LocalContentBehindHeader provides true,
                LocalHeaderInset provides remember(padding) { HeaderInset(padding) }
            ) {
                if (!glass || glassBackdrop != null) {
                    content(padding)
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .layerBackdrop(ownBackdrop)
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        content(padding)
                    }
                }
            }
        }
    }
}

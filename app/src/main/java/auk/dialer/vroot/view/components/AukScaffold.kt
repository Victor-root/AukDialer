package auk.dialer.vroot.view.components

import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import auk.dialer.vroot.view.theme.LocalContentBehindHeader
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.view.theme.LocalCollapsingHeader
import auk.dialer.vroot.view.theme.LocalEdgeToEdge
import auk.dialer.vroot.view.theme.aukCollapsingHeader
import auk.dialer.vroot.view.theme.aukSampleStatusBarContent
import auk.dialer.vroot.view.theme.rememberStatusBarSampler

/**
 * The Scaffold of a screen under an accent header, which behaves as the main screen's does: with
 * edge to edge on, the header slides away as the content scrolls up and comes back as it scrolls
 * down, the status bar icons keep readable over what then shows behind them, and a scroll to top
 * button brings the header back with the list. With edge to edge off the header stays put.
 * [collapsing] off keeps a header still, for content hosted under another screen's collapsing header.
 *
 * With the glass effect on, the header is a [GlassHeader] instead, which stays put as the bottom bar
 * does, and the content runs on behind it: see [LocalContentBehindHeader]. The header and the floating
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
    glassBackdrop: LayerBackdrop? = null,
    glassHeaderMargin: Dp = 16.dp,
    content: @Composable (PaddingValues) -> Unit
) {
    // A header hosted by another screen is that screen's to draw.
    val glass = collapsing && rememberGlassEnabled()
    val ownBackdrop = rememberLayerBackdrop()
    val backdrop = glassBackdrop ?: ownBackdrop
    val collapses = collapsing && !glass && LocalEdgeToEdge.current
    val statusBarSampler = rememberStatusBarSampler(scrollBehavior, enabled = collapses)

    CompositionLocalProvider(LocalCollapsingHeader provides scrollBehavior.takeIf { collapses }) {
        Scaffold(
            modifier = if (collapses) {
                modifier
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .aukSampleStatusBarContent(statusBarSampler)
            } else {
                modifier
            },
            topBar = {
                if (glass) {
                    GlassHeader(backdrop, glassHeaderMargin, topBar)
                } else {
                    Box(modifier = if (collapses) Modifier.aukCollapsingHeader(scrollBehavior) else Modifier) {
                        topBar()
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
            if (!glass) {
                content(padding)
                return@Scaffold
            }
            CompositionLocalProvider(
                LocalContentBehindHeader provides true,
                LocalHeaderInset provides remember(padding) { HeaderInset(padding) }
            ) {
                if (glassBackdrop != null) {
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

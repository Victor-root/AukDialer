package auk.dialer.vroot.view.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import auk.dialer.vroot.view.theme.AukMotion
import auk.dialer.vroot.view.theme.AukShapeDefaults
import auk.dialer.vroot.view.theme.LocalCardRoundness
import auk.dialer.vroot.view.theme.aukCornerDp

/**
 * A sheet that comes down from the top of the screen, under the header's chips that open it, with
 * the screen dimmed below. [content] is given [close], which plays the way out before [onDismissRequest].
 */
@Composable
fun AukTopSheet(
    onDismissRequest: () -> Unit,
    title: String,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close: () -> Unit = { visible.targetState = false }
    LaunchedEffect(visible.currentState, visible.targetState) {
        if (!visible.currentState && !visible.targetState) onDismissRequest()
    }

    val roundness = LocalCardRoundness.current
    val bottomCorner = aukCornerDp(AukShapeDefaults.BaseExtraLarge, roundness)
    val container = MaterialTheme.colorScheme.surfaceContainerLow
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * MaxHeightShare

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // The dimming is drawn here, and the bars' icons follow the sheet that comes under them.
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = container.luminance() > 0.5f
            }
        }
        Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visibleState = visible,
                enter = fadeIn(AukMotion.effectsDefault()),
                exit = fadeOut(AukMotion.effectsFast())
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = ScrimAlpha))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() }
                )
            }
            AnimatedVisibility(
                visibleState = visible,
                modifier = Modifier.align(Alignment.TopCenter),
                enter = slideInVertically(AukMotion.spatialDefault<IntOffset>()) { -it } + fadeIn(AukMotion.effectsDefault()),
                exit = slideOutVertically(AukMotion.spatialFast<IntOffset>()) { -it } + fadeOut(AukMotion.effectsFast())
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Taps on the sheet itself are not taps on the dimmed screen.
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                    shape = RoundedCornerShape(bottomStart = bottomCorner, bottomEnd = bottomCorner),
                    color = container,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Column(
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(top = 16.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxHeight)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            content(close)
                        }
                        // The grip, at the edge the sheet is dragged by in other apps.
                        Box(
                            Modifier
                                .padding(top = 8.dp)
                                .width(32.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = GripAlpha))
                        )
                    }
                }
            }
        }
    }
}

private const val MaxHeightShare = 0.7f
private const val ScrimAlpha = 0.32f
private const val GripAlpha = 0.4f

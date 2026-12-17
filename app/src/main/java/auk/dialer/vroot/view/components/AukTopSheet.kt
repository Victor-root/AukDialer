package auk.dialer.vroot.view.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import auk.dialer.vroot.view.theme.AukShapeDefaults
import auk.dialer.vroot.view.theme.LocalCardRoundness
import auk.dialer.vroot.view.theme.aukCornerDp

/**
 * A sheet that comes down from the top of the screen, with the screen dimmed below. It follows the
 * finger on its grip and goes back up when let go past a third of the way or flicked. [content] is
 * given [close], which plays the way out before [onDismissRequest].
 */
@Composable
fun AukTopSheet(
    onDismissRequest: () -> Unit,
    title: String,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    // How much of the sheet is down: 0 hidden above the screen, 1 at rest.
    val shown = remember { Animatable(0f) }
    var sheetHeight by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    suspend fun settle(target: Float, spec: AnimationSpec<Float>) {
        shown.animateTo(target, spec)
    }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                settle(0f, tween(ExitMillis, easing = AccelerateEasing))
                onDismissRequest()
            }
        }
    }
    LaunchedEffect(Unit) { settle(1f, tween(EnterMillis, easing = DecelerateEasing)) }

    val roundness = LocalCardRoundness.current
    val bottomCorner = aukCornerDp(AukShapeDefaults.BaseExtraLarge, roundness)
    val sheetShape = RoundedCornerShape(bottomStart = bottomCorner, bottomEnd = bottomCorner)
    val container = MaterialTheme.colorScheme.surfaceContainerLow
    val backdrop = LocalScreenBackdrop.current?.use()
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * MaxHeightShare
    val dragState = rememberDraggableState { delta ->
        if (!closing && sheetHeight > 0) {
            scope.launch { shown.snapTo((shown.value + delta / sheetHeight).coerceIn(0f, 1f)) }
        }
    }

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
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shown.value }
                    .background(Color.Black.copy(alpha = ScrimAlpha))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() }
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { sheetHeight = it.height }
                    // Hidden above the screen, then down to rest: not faded, so nothing of the screen shows through.
                    .graphicsLayer { translationY = -(1f - shown.value) * size.height }
                    .glass(backdrop, sheetShape, container, GlassPanelAlpha, GlassPanelBlur)
                    // Taps on the sheet itself are not taps on the dimmed screen.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                shape = sheetShape,
                color = glassContainerColor(backdrop, container),
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Column(
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = 16.dp),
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
                    // The grip: the sheet follows the finger on it, and goes back up or settles when let go.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(GripAreaHeight)
                            .draggable(
                                state = dragState,
                                orientation = Orientation.Vertical,
                                onDragStopped = { velocity ->
                                    if (shown.value < DismissBelow || velocity < -FlickVelocity) {
                                        close()
                                    } else {
                                        settle(1f, tween(EnterMillis, easing = DecelerateEasing))
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(36.dp)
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

private val DecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val AccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
private const val EnterMillis = 320
private const val ExitMillis = 220
private val GripAreaHeight = 32.dp
private const val DismissBelow = 0.67f
private const val FlickVelocity = 800f
private const val MaxHeightShare = 0.7f
private const val ScrimAlpha = 0.32f
private const val GripAlpha = 0.4f

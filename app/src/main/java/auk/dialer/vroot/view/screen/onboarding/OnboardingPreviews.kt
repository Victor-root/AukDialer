package auk.dialer.vroot.view.screen.onboarding

import android.provider.CallLog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellular4Bar
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import auk.dialer.vroot.controller.util.formatTime
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.BottomBar
import auk.dialer.vroot.view.components.CallLogTile
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.theme.LocalHeaderColor
import auk.dialer.vroot.view.theme.LocalOnHeaderColor
import com.ramcosta.composedestinations.navigation.EmptyDestinationsNavigator
import kotlin.math.roundToInt

/** The width of the phone screen a preview lays its content out for, before shrinking it: a current phone's. */
private val PreviewScreenWidth = 412.dp

/**
 * The status and navigation bars of that screen. Taller than the frame's corners once shrunk, so
 * nothing of the app's own bars reaches into them.
 */
private val PreviewStatusBarHeight = 44.dp
private val PreviewNavigationBarHeight = 44.dp

/** How far the status bar's time and icons stay from the frame's sides, clear of its corners. */
private val PreviewStatusBarSideMargin = 28.dp

/** The frame's corners, about a phone screen's for its size. */
private val PreviewCornerRadius = 18.dp

/**
 * Real screens of the app, laid out as on a phone then shrunk into a [width] by [height] frame, and
 * not to be tapped: they show what a choice looks like, the controls around them make it. The
 * system bars take [systemBarsColor], the headers' as in the app; null for a screen drawn behind them.
 * [overlay] lies over all of it, told where the bars are.
 */
@Composable
internal fun PhonePreview(
    modifier: Modifier = Modifier,
    width: Dp = 190.dp,
    height: Dp = 400.dp,
    systemBarsColor: Color? = LocalHeaderColor.current,
    overlay: (@Composable (bars: WindowInsets) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val frame = RoundedCornerShape(PreviewCornerRadius)
    val scale = width / PreviewScreenWidth
    Box(
        modifier = modifier
            .size(width, height)
            .clip(frame)
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, frame)
            .background(MaterialTheme.colorScheme.surface)
            .clearAndSetSemantics {}
    ) {
        Layout(
            // The system bars belong to the real screen, not to the miniature one.
            content = {
                // The bars' colour lies under the whole screen: shrunk, the edges between the bars and
                // the content fall between pixels, where the frame's own background would show as a line.
                Column(
                    Modifier
                        .consumeWindowInsets(WindowInsets.systemBars)
                        .then(if (systemBarsColor != null) Modifier.background(systemBarsColor) else Modifier)
                ) {
                    if (systemBarsColor != null) Spacer(Modifier.height(PreviewStatusBarHeight))
                    Box(Modifier.weight(1f)) { content() }
                    if (systemBarsColor != null) Spacer(Modifier.height(PreviewNavigationBarHeight))
                }
                // Over the whole screen, bars included, as a menu or a dialog lies over the real one.
                if (overlay != null) {
                    Box(Modifier.consumeWindowInsets(WindowInsets.systemBars)) {
                        overlay(
                            if (systemBarsColor != null) WindowInsets(top = PreviewStatusBarHeight, bottom = PreviewNavigationBarHeight)
                            else WindowInsets(0)
                        )
                    }
                }
                // Drawn by the system over everything: on the bar's colour when there is one, on the
                // screen's own otherwise, a menu's sheet or a screen drawn behind the bars.
                PreviewSystemBarsContent(
                    color = if (systemBarsColor != null && overlay == null) LocalOnHeaderColor.current
                    else MaterialTheme.colorScheme.onSurface
                )
            },
            modifier = Modifier.fillMaxSize()
        ) { measurables, constraints ->
            val screenSize = Constraints.fixed(
                (constraints.maxWidth / scale).roundToInt(),
                (constraints.maxHeight / scale).roundToInt()
            )
            // The screen, then whatever lies over it, each shrunk the same way.
            val layers = measurables.map { it.measure(screenSize) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                layers.forEach { layer ->
                    layer.placeWithLayer(0, 0) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
        )
    }
}

/**
 * What the system draws in the miniature screen's bars: the time, Wi-Fi, mobile signal and battery
 * in the status bar, clear of the frame's corners, and the gesture handle in the navigation bar.
 */
@Composable
private fun PreviewSystemBarsContent(color: Color) {
    val context = LocalContext.current
    val time = remember { formatTime(context, System.currentTimeMillis()) }
    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalContentColor provides color) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PreviewStatusBarHeight)
                    .padding(horizontal = PreviewStatusBarSideMargin),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = time, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = color)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.SignalCellular4Bar, contentDescription = null, modifier = Modifier.size(15.dp))
                    Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(17.dp))
                }
            }
        }
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(PreviewNavigationBarHeight),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(width = 108.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.7f))
            )
        }
    }
}

/** A frame centred on the page. */
@Composable
internal fun CenteredPreview(
    overlay: (@Composable (bars: WindowInsets) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PhonePreview(overlay = overlay, content = content)
    }
}

/**
 * A miniature screen: its [header], then its [content] on the screen's background. That background
 * starts under the header rather than behind it: shrunk, the header's top edge falls between pixels,
 * and a background behind it showed through as a pale line.
 */
@Composable
internal fun PreviewScreen(header: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        header()
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.surface),
            content = content
        )
    }
}

/** The recents tab as the app shows it, header and navigation included, with made-up calls. */
@Composable
internal fun RecentsPreview(showBottomBar: Boolean = true) {
    val calls = remember { sampleCalls() }
    PreviewScreen(
        header = {
            TopBar(
                navigator = EmptyDestinationsNavigator,
                title = stringResource(R.string.nav_recents),
                search = rememberHeaderSearchState(),
                onMenuClick = if (showBottomBar) null else ({})
            )
        }
    ) {
        AukExpressiveCard(modifier = Modifier.padding(12.dp)) {
            calls.forEach { call -> CallLogTile(log = call, onTileClick = {}, onButtonClick = {}) }
        }
        Box(modifier = Modifier.weight(1f))
        if (showBottomBar) {
            BottomBar(
                navController = rememberNavController(),
                navigator = EmptyDestinationsNavigator,
                pagerState = rememberPagerState { PreferenceManager.TAB_RECORDINGS + 1 },
                onPageSelected = {}
            )
        }
    }
}

private fun sampleCalls(): List<CallLogEntry> {
    val now = System.currentTimeMillis()
    return listOf(
        Triple("Olivia Bennett", CallLog.Calls.INCOMING_TYPE, 25L),
        Triple("Liam Carter", CallLog.Calls.OUTGOING_TYPE, 95L),
        Triple("Emma Brooks", CallLog.Calls.MISSED_TYPE, 180L),
        Triple("Noah Patel", CallLog.Calls.INCOMING_TYPE, 300L),
    ).mapIndexed { index, (name, type, minutesAgo) ->
        CallLogEntry(
            id = index.toLong(),
            number = "+1202555014$index",
            name = name,
            type = type,
            date = now - minutesAgo * 60_000,
            duration = 0,
            photoUri = null,
            contactId = null
        )
    }
}

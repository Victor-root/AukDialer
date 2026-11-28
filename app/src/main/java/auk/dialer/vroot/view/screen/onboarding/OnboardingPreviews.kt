package auk.dialer.vroot.view.screen.onboarding

import android.provider.CallLog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.pager.rememberPagerState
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
import com.ramcosta.composedestinations.navigation.EmptyDestinationsNavigator
import kotlin.math.roundToInt

/** The width of the phone screen a preview lays its content out for, before shrinking it. */
private val PreviewScreenWidth = 360.dp

/** The status and navigation bars of that screen, which keep the content clear of its rounded corners. */
private val PreviewSystemBarHeight = 24.dp

/**
 * Real screens of the app, laid out as on a phone then shrunk into a [width] by [height] frame, and
 * not to be tapped: they show what a choice looks like, the controls around them make it. The
 * system bars take [systemBarsColor], the headers' as in the app; null for a screen drawn behind them.
 */
@Composable
internal fun PhonePreview(
    modifier: Modifier = Modifier,
    width: Dp = 190.dp,
    height: Dp = 400.dp,
    systemBarsColor: Color? = LocalHeaderColor.current,
    content: @Composable () -> Unit
) {
    val frame = RoundedCornerShape(24.dp)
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
                Column(Modifier.consumeWindowInsets(WindowInsets.systemBars)) {
                    systemBarsColor?.let { Box(Modifier.fillMaxWidth().height(PreviewSystemBarHeight).background(it)) }
                    Box(Modifier.weight(1f)) { content() }
                    systemBarsColor?.let { Box(Modifier.fillMaxWidth().height(PreviewSystemBarHeight).background(it)) }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) { measurables, constraints ->
            val screen = measurables.first().measure(
                Constraints.fixed(
                    (constraints.maxWidth / scale).roundToInt(),
                    (constraints.maxHeight / scale).roundToInt()
                )
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                screen.placeWithLayer(0, 0) {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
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

/** A frame centred on the page. */
@Composable
internal fun CenteredPreview(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PhonePreview(content = content)
    }
}

/** The recents tab as the app shows it, header and navigation included, with made-up calls. */
@Composable
internal fun RecentsPreview(showBottomBar: Boolean = true) {
    val calls = remember { sampleCalls() }
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        TopBar(
            navigator = EmptyDestinationsNavigator,
            title = stringResource(R.string.nav_recents),
            search = rememberHeaderSearchState(),
            onMenuClick = if (showBottomBar) null else ({})
        )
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

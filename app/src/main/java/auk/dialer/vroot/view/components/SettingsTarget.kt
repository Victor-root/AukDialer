package auk.dialer.vroot.view.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * The setting a search result leads to: the [page] it is on and the [title] of its row, or of the row
 * in [fallback] while that one is not shown. The page scrolls to the row, which lights up.
 */
@Stable
class SettingsTarget {
    var page by mutableStateOf<Any?>(null)
        private set
    var title by mutableStateOf<String?>(null)
        private set
    private var fallback: String? = null
    internal var row: LayoutCoordinates? = null

    fun set(page: Any, title: String, fallback: String?) {
        row = null
        this.fallback = fallback
        this.title = title
        this.page = page
    }

    internal fun useFallback(): Boolean {
        title = fallback ?: return false
        fallback = null
        return true
    }

    internal fun clear() {
        page = null
        title = null
        fallback = null
        row = null
    }
}

/** Given to the settings' screens only: rows elsewhere have nothing to look for. */
val LocalSettingsTarget = staticCompositionLocalOf<SettingsTarget?> { null }

private const val FlashMillis = 350
private const val FlashHoldMillis = 500L
private const val FlashAlpha = 0.22f
// The screen is still sliding in: lit at once, the row would be dark again by the time it is there.
private const val ArrivalMillis = 350L
private const val TargetPosition = 0.35f

/** The list of the settings' [page], which goes to the row a search result asked for, once. */
@Composable
fun rememberSettingsListState(page: Any): LazyListState {
    val listState = rememberLazyListState()
    val target = LocalSettingsTarget.current
    LaunchedEffect(target?.page) {
        if (target == null || target.page != page) return@LaunchedEffect
        // The list may come a few frames after its state, on a screen still being built.
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        if (!listState.findRow(target) && !(target.useFallback() && listState.findRow(target))) {
            listState.scrollToItem(0)
            target.clear()
        }
    }
    return listState
}

/** Goes down the list until the row is laid out, then sets it in the upper part of the screen. */
private suspend fun LazyListState.findRow(target: SettingsTarget): Boolean {
    var index = 0
    while (target.row?.isAttached != true) {
        if (index >= layoutInfo.totalItemsCount) return false
        scrollToItem(index++)
        // One frame to compose the item, the next to have its place.
        withFrameNanos {}
        withFrameNanos {}
    }
    val row = target.row ?: return false
    scrollBy(row.positionInRoot().y - row.findRootCoordinates().size.height * TargetPosition)
    return true
}

/** On the row titled [title]: tells where it is while a search result leads to it, and lights it up. */
@Composable
fun settingsTargetModifier(title: String): Modifier {
    val target = LocalSettingsTarget.current ?: return Modifier
    if (target.title != title) return Modifier
    val flash = remember { Animatable(0f) }
    val color = MaterialTheme.colorScheme.primary
    val cardPadding = cardHorizontalPadding(isCompact = false)
    LaunchedEffect(Unit) {
        delay(ArrivalMillis)
        flash.animateTo(FlashAlpha, tween(FlashMillis))
        delay(FlashHoldMillis)
        flash.animateTo(0f, tween(FlashMillis * 2))
        target.clear()
    }
    return Modifier
        .onGloballyPositioned { target.row = it }
        .drawBehind {
            // Across the whole card, whose own padding keeps the row in from its edges.
            val edge = cardPadding.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(-edge, 0f),
                size = Size(size.width + edge * 2, size.height),
                cornerRadius = CornerRadius(20.dp.toPx()),
                alpha = flash.value
            )
        }
}

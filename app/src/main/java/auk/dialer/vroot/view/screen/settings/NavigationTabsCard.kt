package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import android.view.HapticFeedbackConstants
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.aukSwitchColors
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.navigationTabIcon
import auk.dialer.vroot.view.components.navigationTabLabel

/**
 * The tabs, each with its place and whether it shows, in the bottom bar or the side menu alike: a
 * switch shows or hides one, its handle held drags it to another place: a finger that only scrolls
 * the page over the handles moves nothing. The last tab showing cannot be hidden.
 */
@Composable
internal fun NavigationTabsCard(
    title: String,
    order: List<Int>,
    hidden: Set<Int>,
    onChange: (order: List<Int>, hidden: Set<Int>) -> Unit
) {
    val view = LocalView.current
    val visibleTabs = order.filter { !hidden.contains(it) }
    // Read by the drag, which outlives the composition it started in.
    val currentOrder by rememberUpdatedState(order)
    val currentHidden by rememberUpdatedState(hidden)
    val currentOnChange by rememberUpdatedState(onChange)
    // Each row's top and height in the card, to tell when a dragged row has passed its neighbour.
    val rows = remember { mutableStateMapOf<Int, RowSpan>() }
    var draggedTab by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    fun move(tabId: Int, delta: Int) {
        val index = currentOrder.indexOf(tabId)
        val target = index + delta
        if (index < 0 || target !in currentOrder.indices) return
        val reordered = currentOrder.toMutableList().apply { add(target, removeAt(index)) }
        ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK)
        currentOnChange(reordered, currentHidden)
    }

    // Swaps the dragged row with a neighbour once its middle has gone past the neighbour's, keeping
    // it under the finger: the offset loses what the swap moved it by.
    fun drag(tabId: Int, delta: Float) {
        dragOffset += delta
        val index = currentOrder.indexOf(tabId)
        val dragged = rows[tabId] ?: return
        val middle = dragged.top + dragOffset + dragged.height / 2
        val next = currentOrder.getOrNull(index + 1)?.let { it to rows[it] }
        val previous = currentOrder.getOrNull(index - 1)?.let { it to rows[it] }
        if (next != null && next.second != null && middle > next.second!!.middle) {
            val (nextTab, span) = next.first to next.second!!
            val newTop = span.top + span.height - dragged.height
            rows[nextTab] = RowSpan(dragged.top, span.height)
            rows[tabId] = RowSpan(newTop, dragged.height)
            dragOffset -= newTop - dragged.top
            move(tabId, 1)
        } else if (previous != null && previous.second != null && middle < previous.second!!.middle) {
            val (previousTab, span) = previous.first to previous.second!!
            rows[previousTab] = RowSpan(dragged.top + dragged.height - span.height, span.height)
            rows[tabId] = RowSpan(span.top, dragged.height)
            dragOffset += dragged.top - span.top
            move(tabId, -1)
        }
    }

    val moveUpLabel = stringResource(R.string.settings_bottom_nav_move_up)
    val moveDownLabel = stringResource(R.string.settings_bottom_nav_move_down)
    val dragLabel = stringResource(R.string.settings_bottom_nav_drag)

    AukExpressiveCard(title = title) {
        order.forEachIndexed { index, tabId ->
            // Keyed by tab, so that a row being dragged keeps its gesture as the order changes.
            key(tabId) {
                val isVisible = !hidden.contains(tabId)
                val isDragged = draggedTab == tabId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coordinates ->
                            if (draggedTab != tabId) {
                                rows[tabId] = RowSpan(coordinates.positionInParent().y, coordinates.size.height.toFloat())
                            }
                        }
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragged) dragOffset else 0f
                            shadowElevation = if (isDragged) 6.dp.toPx() else 0f
                            shape = RoundedCornerShape(16.dp)
                            clip = isDragged
                        }
                        .background(
                            if (isDragged) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
                            RoundedCornerShape(16.dp)
                        )
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(moveUpLabel) { move(tabId, -1); true })
                                if (index < order.lastIndex) add(CustomAccessibilityAction(moveDownLabel) { move(tabId, 1); true })
                            }
                        }
                        .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                navigationTabIcon(tabId),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = navigationTabLabel(tabId),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isVisible) {
                                stringResource(R.string.settings_bottom_nav_position, visibleTabs.indexOf(tabId) + 1)
                            } else {
                                stringResource(R.string.settings_bottom_nav_hidden)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val tabLabel = navigationTabLabel(tabId)
                    Switch(
                        modifier = Modifier.semantics { contentDescription = tabLabel },
                        checked = isVisible,
                        enabled = !isVisible || visibleTabs.size > 1,
                        onCheckedChange = { checked ->
                            val newHidden = if (checked) hidden - tabId else hidden + tabId
                            onChange(order, newHidden)
                        },
                        colors = aukSwitchColors()
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .pointerInput(tabId) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                        draggedTab = tabId
                                        dragOffset = 0f
                                    },
                                    onDragEnd = { draggedTab = null; dragOffset = 0f },
                                    onDragCancel = { draggedTab = null; dragOffset = 0f }
                                ) { change, amount ->
                                    change.consume()
                                    drag(tabId, amount.y)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.DragHandle,
                            contentDescription = dragLabel,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (index < order.lastIndex) {
                    AukDivider(Modifier.padding(horizontal = 16.dp))
                }
            }
        }
        GestureHint(Icons.Default.DragHandle, dragLabel)
    }
}

/** Where a row of the tabs card lies: its top in the card, and its height. */
private data class RowSpan(val top: Float, val height: Float) {
    val middle: Float get() = top + height / 2
}

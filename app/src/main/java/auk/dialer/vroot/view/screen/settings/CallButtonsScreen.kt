package auk.dialer.vroot.view.screen.settings

import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.HapticFeedbackConstants
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import auk.dialer.vroot.view.components.AukSectionHeader
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.components.rememberGlassPage
import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.components.LocalGlassBackdrop
import auk.dialer.vroot.view.screen.ActiveCallControls
import auk.dialer.vroot.view.screen.CallButton
import auk.dialer.vroot.view.screen.ExpressiveBackground
import auk.dialer.vroot.view.screen.callButtonsShowAction
import auk.dialer.vroot.view.screen.getCallButtonOrder
import auk.dialer.vroot.view.screen.resetCallButtons
import auk.dialer.vroot.view.screen.setCallButtonOrder
import auk.dialer.vroot.view.screen.setCallButtonsShowAction
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import androidx.compose.runtime.CompositionLocalProvider
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject

/**
 * The call screen's buttons, laid out on a live sample of the call screen: a long press picks a
 * button up and a drag puts it in another place, a tap shows how it looks on and off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun CallButtonsScreen(navigator: DestinationsNavigator) {
    val prefs = koinInject<PreferenceManager>()
    var order by remember { mutableStateOf(prefs.getCallButtonOrder()) }
    var showAction by remember { mutableStateOf(prefs.callButtonsShowAction()) }
    // The page stays still while a button is carried, or it scrolled away under the finger.
    var dragging by remember { mutableStateOf(false) }

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.CallButtons),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_call_buttons)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = rememberSettingsListState(SettingsPage.CallButtons),
            userScrollEnabled = !dragging,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                AukExpressiveCard {
                    // The title and, at its end, a reset that needs no words beside the preview.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AukSectionHeader(
                            title = stringResource(R.string.settings_bottom_nav_preview),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(
                            onClick = {
                                prefs.resetCallButtons()
                                order = prefs.getCallButtonOrder()
                                showAction = prefs.callButtonsShowAction()
                            }
                        ) {
                            Icon(Icons.Outlined.Restore, contentDescription = stringResource(R.string.settings_bottom_nav_reset))
                        }
                    }
                    CallButtonsPreview(
                        order = order,
                        showAction = showAction,
                        recordingEnabled = remember { prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING, false) },
                        backgroundStyle = remember {
                            prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, PreferenceManager.CALL_BACKGROUND_ANIMATED)
                        },
                        onOrderChange = { order = it },
                        onDraggingChange = { dragging = it },
                        onDrop = { prefs.setCallButtonOrder(order) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.TouchApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.settings_call_buttons_hint),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                AukExpressiveCard {
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_call_buttons_show_action),
                        supporting = stringResource(R.string.settings_call_buttons_show_action_supporting),
                        leadingIcon = Icons.AutoMirrored.Outlined.VolumeUp,
                        checked = showAction,
                        onCheckedChange = {
                            showAction = it
                            prefs.setCallButtonsShowAction(it)
                        }
                    )
                }
            }
        }
    }
}

/** The lift of a button picked up to be moved. */
private const val DraggedScale = 1.08f

/**
 * A sample active call at a phone's layout shrunk to the card's width, with the call screen's own
 * buttons: the same composable, so the sample cannot drift from the real screen.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun CallButtonsPreview(
    order: List<CallButton>,
    showAction: Boolean,
    recordingEnabled: Boolean,
    backgroundStyle: Int,
    onOrderChange: (List<CallButton>) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    onDrop: () -> Unit
) {
    val view = LocalView.current
    var muted by remember { mutableStateOf(false) }
    var onSpeaker by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }

    // Read by the drag, which outlives the composition it started in.
    val currentOrder by rememberUpdatedState(order)
    val currentOnOrderChange by rememberUpdatedState(onOrderChange)
    // Each button's place in the controls, unscaled, to tell which one a dragged button is over.
    val cells = remember { mutableStateMapOf<CallButton, Rect>() }
    val controls = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var dragged by remember { mutableStateOf<CallButton?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    // Moves the dragged button into the place of the one under its middle; the offset loses what the
    // move shifted it by, so it stays under the finger.
    fun drag(button: CallButton, delta: Offset) {
        dragOffset += delta
        val from = cells[button] ?: return
        val middle = from.center + dragOffset
        val target = cells.entries.firstOrNull { (other, rect) -> other != button && rect.contains(middle) } ?: return
        val reordered = currentOrder.toMutableList().apply {
            add(currentOrder.indexOf(target.key), removeAt(currentOrder.indexOf(button)))
        }
        dragOffset -= target.value.topLeft - from.topLeft
        cells[button] = target.value
        ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK)
        currentOnOrderChange(reordered)
    }

    fun drop() {
        dragged = null
        dragOffset = Offset.Zero
        onDraggingChange(false)
        onDrop()
    }

    fun move(button: CallButton, by: Int) {
        val index = currentOrder.indexOf(button)
        val target = index + by
        if (target !in currentOrder.indices) return
        currentOnOrderChange(currentOrder.toMutableList().apply { add(target, removeAt(index)) })
        onDrop()
    }

    val moveEarlier = stringResource(R.string.settings_call_buttons_move_earlier)
    val moveLater = stringResource(R.string.settings_call_buttons_move_later)
    val glass = rememberGlassPage()

    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        val scale = maxWidth / PreviewScreenWidth
        val shape = RoundedCornerShape(28.dp)
        // Only the bottom of the call screen, where the buttons are, laid out at a phone's width and
        // shrunk to the card's: the frame takes the shrunk size.
        Box(
            modifier = Modifier
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .layout { measurable, _ ->
                    val placeable = measurable.measure(Constraints.fixedWidth(PreviewScreenWidth.roundToPx()))
                    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
                        placeable.placeWithLayer(0, 0) {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                    }
                }
        ) {
            ExpressiveBackground(
                photoUri = null,
                backgroundUri = null,
                style = backgroundStyle,
                modifier = Modifier.matchParentSize().then(glass.contentModifier)
            )
            CompositionLocalProvider(LocalGlassBackdrop provides glass.backdrop) {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 28.dp)) {
                        LookaheadScope {
                            ActiveCallControls(
                                callState = if (holding) Call.STATE_HOLDING else Call.STATE_ACTIVE,
                                isMuted = muted,
                                audioState = CallAudioState(
                                    muted,
                                    if (onSpeaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE,
                                    CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER
                                ),
                                showKeypad = false,
                                recordingEnabled = recordingEnabled,
                                isRecording = recording,
                                compact = false,
                                onToggleMute = { muted = !muted },
                                onToggleKeypad = {},
                                onAudioClick = { onSpeaker = !onSpeaker },
                                onAddCall = {},
                                onToggleHold = { holding = !holding },
                                canMessage = true,
                                onMessage = {},
                                onToggleRecording = { recording = !recording },
                                onEndCall = {},
                                modifier = Modifier.onGloballyPositioned { controls[0] = it },
                                order = order,
                                showAction = showAction,
                                audioActionRoute = if (onSpeaker) CallAudioState.ROUTE_EARPIECE else CallAudioState.ROUTE_SPEAKER,
                                draggedButton = dragged,
                                buttonModifier = { button ->
                                    val index = order.indexOf(button)
                                    Modifier
                                        .onGloballyPositioned { coordinates ->
                                            val parent = controls[0] ?: return@onGloballyPositioned
                                            if (dragged != button) cells[button] = parent.localBoundingBoxOf(coordinates)
                                        }
                                        .pointerInput(button) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                    dragOffset = Offset.Zero
                                                    dragged = button
                                                    onDraggingChange(true)
                                                },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    drag(button, amount)
                                                },
                                                onDragEnd = { drop() },
                                                onDragCancel = { drop() }
                                            )
                                        }
                                        .semantics {
                                            customActions = buildList {
                                                if (index > 0) add(CustomAccessibilityAction(moveEarlier) { move(button, -1); true })
                                                if (index < order.lastIndex) add(CustomAccessibilityAction(moveLater) { move(button, 1); true })
                                            }
                                        }
                                        .then(
                                            if (dragged == button) {
                                                Modifier
                                                    .zIndex(1f)
                                                    .graphicsLayer {
                                                        translationX = dragOffset.x
                                                        translationY = dragOffset.y
                                                        scaleX = DraggedScale
                                                        scaleY = DraggedScale
                                                    }
                                            } else {
                                                Modifier.animateBounds(this@LookaheadScope)
                                            }
                                        )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

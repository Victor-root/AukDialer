package auk.dialer.vroot.view.components

import auk.dialer.vroot.controller.journal.notedTouches
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.onClick
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.window.PopupProperties
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import auk.dialer.vroot.R
import auk.dialer.vroot.view.theme.LocalCardRoundness
import auk.dialer.vroot.view.theme.animateCornerDpAsState
import auk.dialer.vroot.view.theme.callColors
import auk.dialer.vroot.view.theme.AukMaterialShapes
import auk.dialer.vroot.view.theme.AukMorphShape
import auk.dialer.vroot.view.theme.AukMotion
import auk.dialer.vroot.view.theme.AukShapeDefaults
import auk.dialer.vroot.view.theme.rememberAukMorph
import auk.dialer.vroot.view.theme.rememberAukMorphShape
import auk.dialer.vroot.view.theme.aukCornerDp

@Immutable
data class AukDialogAction(
    val label: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
    val enabled: Boolean = true
)

private val DialogMaxWidth = 560.dp
// Kept small on both sides: on a phone the lists inside need the width more than the margins do.
private val DialogScreenMargin = 16.dp
private val DialogContentPadding = 16.dp
private val DialogActionHeight = 52.dp
private val DialogHeaderTileSize = 64.dp
private val DialogHeaderIconSize = 32.dp
private val SelectionTileSize = 44.dp
private val SelectionIconSize = 20.dp
private val SelectionPreviewSize = 60.dp
private val ColorPickerSpacing = 12.dp
private const val ColorPickerColumns = 5
private const val ScrimAlpha = 0.32f
private const val DisabledAlpha = 0.38f
private const val DialogEnterScale = 0.9f

/** Under this height a dialog needs all its room for what it holds. */
private val DialogRoomyHeight = 480.dp

/** Whether the keyboard, a small phone or one turned leaves a dialog little height. */
@Composable
private fun isDialogCramped(): Boolean {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current
    val keyboard = WindowInsets.ime
    val cramped by remember(density, window, keyboard) {
        derivedStateOf { with(density) { (window.containerSize.height - keyboard.getBottom(density)).toDp() < DialogRoomyHeight } }
    }
    return cramped
}

@Composable
fun AukDialog(
    onDismissRequest: () -> Unit,
    title: String? = null,
    icon: ImageVector? = null,
    header: (@Composable () -> Unit)? = null,
    confirmButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    confirmAction: AukDialogAction? = null,
    dismissAction: AukDialogAction? = null,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else DialogEnterScale,
        animationSpec = AukMotion.dialogEnter(),
        label = "AukDialogScale"
    )
    val fade by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = AukMotion.dialogEnterEffects(),
        label = "AukDialogFade"
    )

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            // Drawn under the status and navigation bars, so the scrim dims them like the rest.
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setDimAmount(0f) }

        val scrimColor = MaterialTheme.colorScheme.scrim
        val scrimInteraction = remember { MutableInteractionSource() }
        val dismissLabel = stringResource(R.string.action_close)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(color = scrimColor, alpha = ScrimAlpha * fade) }
                .then(
                    if (dismissOnClickOutside) {
                        Modifier.clickable(
                            interactionSource = scrimInteraction,
                            indication = null,
                            onClickLabel = dismissLabel,
                            onClick = onDismissRequest
                        )
                    } else {
                        Modifier
                    }
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = DialogScreenMargin, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            val destructive = confirmAction?.destructive == true
            val headerContainer = if (destructive) {
                MaterialTheme.callColors.decline
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
            val headerContent = if (destructive) {
                MaterialTheme.callColors.onDecline
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            }

            val roundness = LocalCardRoundness.current
            val dialogCornerDp = aukCornerDp(AukShapeDefaults.BaseExtraLarge, roundness)

            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .widthIn(max = DialogMaxWidth)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = fade
                    }
                    .pointerInput(Unit) { detectTapGestures { } }
                    .animateContentSize(animationSpec = AukMotion.spatialDefault<IntSize>())
                    .semantics { if (title != null) paneTitle = title },
                shape = RoundedCornerShape(dialogCornerDp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (icon != null || header != null || title != null || supportingText != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 28.dp, bottom = 8.dp, start = 24.dp, end = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (header != null) {
                                header()
                            } else if (icon != null && !isDialogCramped()) {
                                val headerMorph = rememberAukMorphShape(AukMaterialShapes.Cookie12Sided, AukMaterialShapes.Circle) { scale }
                                Surface(
                                    modifier = Modifier.size(DialogHeaderTileSize),
                                    shape = headerMorph,
                                    color = headerContainer,
                                    contentColor = headerContent,
                                    shadowElevation = 2.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(DialogHeaderIconSize)
                                        )
                                    }
                                }
                            }

                            if (title != null) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                            }

                            if (supportingText != null) {
                                Text(
                                    text = supportingText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = DialogContentPadding, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        content = content
                    )

                    if (confirmAction != null || dismissAction != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = DialogContentPadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (dismissAction != null) {
                                AukDialogActionButton(
                                    action = dismissAction,
                                    prominent = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (confirmAction != null) {
                                AukDialogActionButton(
                                    action = confirmAction,
                                    prominent = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else if (confirmButton != null || dismissButton != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = DialogContentPadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (dismissButton != null) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    dismissButton()
                                }
                            }
                            if (confirmButton != null) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    confirmButton()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AukDialogActionButton(
    action: AukDialogAction,
    prominent: Boolean,
    modifier: Modifier = Modifier
) {
    val buttonShapes = ButtonDefaults.shapes(
        MaterialTheme.shapes.large,
        MaterialTheme.shapes.medium
    )
    if (prominent) {
        Button(
            onClick = action.onClick,
            shapes = buttonShapes,
            modifier = modifier.heightIn(min = DialogActionHeight),
            enabled = action.enabled,
            // The same red as hanging up a call: full even in the dark theme with vivid colours,
            // where error itself is a pastel.
            colors = if (action.destructive) {
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.callColors.decline,
                    contentColor = MaterialTheme.callColors.onDecline
                )
            } else {
                ButtonDefaults.buttonColors()
            }
        ) {
            Text(
                text = action.label,
                style = MaterialTheme.typography.labelLargeEmphasized,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
        // Grey, so the one coloured button is the action the dialog is for.
        FilledTonalButton(
            onClick = action.onClick,
            shapes = buttonShapes,
            modifier = modifier.heightIn(min = DialogActionHeight),
            enabled = action.enabled,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Text(
                text = action.label,
                style = MaterialTheme.typography.labelLargeEmphasized,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AukConfirmationDialog(
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
    title: String,
    message: String,
    confirmLabel: String = stringResource(R.string.action_confirm),
    dismissLabel: String = stringResource(R.string.action_cancel),
    icon: ImageVector? = null,
    isDestructive: Boolean = false
) {
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        icon = icon,
        confirmAction = AukDialogAction(
            label = confirmLabel,
            onClick = {
                onConfirm()
                onDismissRequest()
            },
            destructive = isDestructive
        ),
        dismissAction = AukDialogAction(
            label = dismissLabel,
            onClick = onDismissRequest
        )
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Asks before deleting [count] contacts: there is no undo, least of all for private ones. */
@Composable
fun ConfirmDeleteContactsDialog(
    count: Int,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit
) {
    AukConfirmationDialog(
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
        title = pluralStringResource(R.plurals.contacts_delete_dialog_title, count, count),
        message = pluralStringResource(R.plurals.contacts_delete_dialog_message, count),
        confirmLabel = stringResource(R.string.action_delete),
        icon = Icons.Default.Delete,
        isDestructive = true
    )
}

@Composable
fun <T> AukSelectionDialog(
    onDismissRequest: () -> Unit,
    title: String,
    items: List<T>,
    itemLabel: (T) -> String,
    onItemSelected: (T) -> Unit,
    itemSupporting: ((T) -> String)? = null,
    icon: ImageVector? = null,
    itemIcon: ((T) -> ImageVector)? = null,
    itemPreview: (@Composable (T) -> Unit)? = null,
    isSelected: (T) -> Boolean = { false },
    isEnabled: (T) -> Boolean = { true },
    dismissLabel: String = stringResource(R.string.action_cancel)
) {
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        icon = icon,
        dismissAction = AukDialogAction(
            label = dismissLabel,
            onClick = onDismissRequest
        )
    ) {
        items.forEach { item ->
            AukSelectionRow(
                label = itemLabel(item),
                onClick = {
                    onItemSelected(item)
                    onDismissRequest()
                },
                supporting = itemSupporting?.invoke(item)?.takeIf { it.isNotBlank() },
                icon = itemIcon?.invoke(item),
                preview = itemPreview?.let { p -> { p(item) } },
                selected = isSelected(item),
                enabled = isEnabled(item)
            )
        }
    }
}

/**
 * The palette as a grid, five to a row, so the whole range is visible at once
 * instead of being dragged through sideways.
 */
@Composable
fun AukColorPickerDialog(
    onDismissRequest: () -> Unit,
    title: String,
    colors: List<Color>,
    selectedColor: Color?,
    onColorSelected: (Color) -> Unit,
    icon: ImageVector? = null,
    colorNames: List<String> = emptyList(),
    dismissLabel: String = stringResource(R.string.action_cancel),
    contentBeforeGrid: (@Composable ColumnScope.(onSelect: () -> Unit) -> Unit)? = null,
    contentAfterGrid: (@Composable ColumnScope.() -> Unit)? = null
) {
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        icon = icon,
        dismissAction = AukDialogAction(
            label = dismissLabel,
            onClick = onDismissRequest
        )
    ) {
        contentBeforeGrid?.invoke(this, onDismissRequest)
        AukSwatchGrid {
            colors.forEachIndexed { index, swatch ->
                key(swatch.value) {
                    AukColorSwatch(
                        color = swatch,
                        selected = swatch == selectedColor,
                        onClick = { onColorSelected(swatch) },
                        name = colorNames.getOrNull(index)
                    )
                }
            }
        }
        contentAfterGrid?.invoke(this)
    }
}

/** Colour swatches, as every dialog lays them out: centred, [ColorPickerColumns] to a row. */
@Composable
fun AukSwatchGrid(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ColorPickerSpacing, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(ColorPickerSpacing),
        maxItemsInEachRow = ColorPickerColumns,
        content = content
    )
}

@Composable
fun AukSelectionRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
    preview: (@Composable () -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    trailingIcon: ImageVector? = null
) {
    val roundness = LocalCardRoundness.current

    val selection by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = AukMotion.shapeMorph(),
        label = "AukSelectionRowMorph"
    )
    val corner by animateCornerDpAsState(
        targetValue = aukCornerDp(
            if (selected) AukShapeDefaults.BaseExtraLarge else AukShapeDefaults.BaseLarge,
            roundness
        ),
        animationSpec = AukMotion.shapeMorph(),
        label = "AukSelectionRowCorner"
    )
    val container by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = AukMotion.colorChange(),
        label = "AukSelectionRowContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = AukMotion.colorChange(),
        label = "AukSelectionRowContent"
    )
    val supportingColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = AukMotion.colorChange(),
        label = "AukSelectionRowSupporting"
    )
    val tileContainer by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        animationSpec = AukMotion.colorChange(),
        label = "AukSelectionRowTile"
    )
    val tileContent by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        animationSpec = AukMotion.colorChange(),
        label = "AukSelectionRowTileContent"
    )

    val tileMorph = rememberAukMorph(AukMaterialShapes.Circle, AukMaterialShapes.Cookie12Sided)
    val tileShape: Shape = AukMorphShape(tileMorph) { selection }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .alpha(if (enabled) 1f else DisabledAlpha),
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = content
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (preview != null) {
                Surface(
                    modifier = Modifier.size(SelectionPreviewSize),
                    shape = RoundedCornerShape(aukCornerDp(AukShapeDefaults.BaseLarge, roundness)),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = if (selected) {
                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        null
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        preview()
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
            } else if (icon != null) {
                Surface(
                    modifier = Modifier.size(SelectionTileSize),
                    shape = tileShape,
                    color = tileContainer,
                    contentColor = tileContent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(SelectionIconSize)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = if (selected) {
                        MaterialTheme.typography.titleMediumEmphasized
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = content
                )
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = supportingColor
                    )
                }
            }

            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(12.dp))
                Icon(imageVector = trailingIcon, contentDescription = null, tint = content)
            } else if (selection > 0f) {
                Spacer(modifier = Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = selection
                            scaleY = selection
                            alpha = selection
                        }
                )
            }
        }
    }
}

@Composable
fun AukBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    supportingText: String? = null,
    sheetState: SheetState = rememberModalBottomSheetState(),
    confirmAction: AukDialogAction? = null,
    dismissAction: AukDialogAction? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val roundness = LocalCardRoundness.current
    val topCorner = aukCornerDp(AukShapeDefaults.BaseExtraLarge, roundness)
    val destructive = confirmAction?.destructive == true

    val backdrop = LocalScreenBackdrop.current?.use()
    val shape = RoundedCornerShape(topStart = topCorner, topEnd = topCorner)
    val container = MaterialTheme.colorScheme.surfaceContainerLow
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        containerColor = glassContainerColor(backdrop, container),
        contentColor = MaterialTheme.colorScheme.onSurface,
        // On glass the handle goes inside the glass: the sheet moves itself in a way glass around it
        // does not follow, and drew it at the top of the screen.
        dragHandle = if (backdrop == null) ({ BottomSheetDefaults.DragHandle() }) else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(backdrop, shape, container, GlassPanelAlpha, GlassPanelBlur),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (backdrop != null) {
                val scope = rememberCoroutineScope()
                val dismissLabel = stringResource(R.string.action_close)
                BottomSheetDefaults.DragHandle(
                    modifier = Modifier.semantics {
                        onClick(label = dismissLabel) {
                            scope.launch { sheetState.hide() }.invokeOnCompletion { onDismissRequest() }
                            true
                        }
                    }
                )
            }
            if (icon != null || title != null || supportingText != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (icon != null) {
                        val sheetHeaderMorph = rememberAukMorphShape(AukMaterialShapes.Cookie12Sided, AukMaterialShapes.Circle) { 0.5f }
                        Surface(
                            modifier = Modifier.size(DialogHeaderTileSize),
                            shape = sheetHeaderMorph,
                            color = if (destructive) {
                                MaterialTheme.callColors.decline
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            contentColor = if (destructive) {
                                MaterialTheme.callColors.onDecline
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            shadowElevation = 2.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(DialogHeaderIconSize)
                                )
                            }
                        }
                    }
                    if (title != null) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (supportingText != null) {
                        Text(
                            text = supportingText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )

            if (confirmAction != null || dismissAction != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissAction != null) {
                        AukDialogActionButton(
                            action = dismissAction,
                            prominent = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (confirmAction != null) {
                        AukDialogActionButton(
                            action = confirmAction,
                            prominent = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
fun AukDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit
) {
    val roundness = LocalCardRoundness.current
    val cornerDp = aukCornerDp(AukShapeDefaults.BaseExtraLarge, roundness)

    MaterialTheme(
        shapes = MaterialTheme.shapes.copy(
            extraSmall = RoundedCornerShape(cornerDp)
        )
    ) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier.notedTouches("menu"),
            offset = offset,
            scrollState = rememberScrollState(),
            properties = properties,
            shape = RoundedCornerShape(cornerDp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            content = content
        )
    }
}

@Composable
fun AukDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    val contentColor = if (destructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        DropdownMenuItem(
            text = text,
            onClick = onClick,
            modifier = modifier,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            enabled = enabled,
            colors = MenuDefaults.itemColors(
                textColor = contentColor,
                leadingIconColor = contentColor,
                trailingIconColor = contentColor
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

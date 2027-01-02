package auk.dialer.vroot.view.components

import auk.dialer.vroot.view.theme.LocalOnHeaderColor
import auk.dialer.vroot.view.theme.LocalBarBandColor
import auk.dialer.vroot.view.theme.LocalHeaderColor
import auk.dialer.vroot.view.theme.readableOn
import androidx.compose.ui.draw.alpha
import auk.dialer.vroot.view.theme.LocalPlainBars
import auk.dialer.vroot.view.theme.softAccentColors
import auk.dialer.vroot.view.theme.animateCornerDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.theme.LocalAccentBarColor
import auk.dialer.vroot.view.theme.LocalOnAccentBarColor
import auk.dialer.vroot.view.theme.LocalCardRoundness
import auk.dialer.vroot.view.theme.LocalVividColors
import auk.dialer.vroot.view.theme.AukMaterialShapes
import auk.dialer.vroot.view.theme.AukMotion
import auk.dialer.vroot.view.theme.AukShapeDefaults
import auk.dialer.vroot.view.theme.rememberAukMorphShape
import auk.dialer.vroot.view.theme.aukCornerDp
import auk.dialer.vroot.view.theme.LocalAccentTextColor
import org.koin.compose.koinInject
import kotlin.math.roundToInt

/** Opacity of an unselected filter chip sitting on the accent band. */
private const val AccentChipContainerAlpha = 0.16f
private val ButtonLabelMinFontSize = 8.sp

object AukElevation {
    val Flat: Dp = 0.dp
    val Raised: Dp = 3.dp
    val Floating: Dp = 6.dp
}

@Immutable
data class AukSurfaceStyle(
    val showCards: Boolean,
    val showDividers: Boolean
)

val LocalAukSurfaceStyle: ProvidableCompositionLocal<AukSurfaceStyle?> =
    staticCompositionLocalOf { null }

@Composable
fun rememberAukSurfaceStyle(prefs: PreferenceManager = koinInject()): AukSurfaceStyle {
    val settingsVersion by prefs.settingsChanged.collectAsState()
    val showCards = remember(settingsVersion) {
        prefs.getBoolean(PreferenceManager.KEY_SHOW_CARDS, true)
    }
    val showDividers = remember(settingsVersion) {
        prefs.getBoolean(PreferenceManager.KEY_SHOW_DIVIDERS, true)
    }
    return remember(showCards, showDividers) { AukSurfaceStyle(showCards, showDividers) }
}

@Composable
fun aukSurfaceStyle(): AukSurfaceStyle {
    val provided = LocalAukSurfaceStyle.current
    if (provided != null) return provided
    return rememberAukSurfaceStyle()
}

object AukListItemDefaults {
    val MinHeight: Dp = 48.dp
    val AvatarSize: Dp = 40.dp
    val CompactAvatarSize: Dp = 42.dp
    val HorizontalPadding: Dp = 6.dp
    val CompactHorizontalPadding: Dp = 10.dp
    val VerticalPadding: Dp = 6.dp
    val CompactVerticalPadding: Dp = 6.dp
    val Spacing: Dp = 12.dp
    val CompactSpacing: Dp = 14.dp
    val TrailingSpacing: Dp = 8.dp
    val TrailingIconSize: Dp = 20.dp

    @Composable
    fun headlineStyle(): TextStyle = MaterialTheme.typography.titleMedium

    @Composable
    fun supportingStyle(): TextStyle = MaterialTheme.typography.bodyMedium

    @Composable
    fun metaStyle(): TextStyle = MaterialTheme.typography.labelMedium

    @Composable
    fun shape(): Shape = MaterialTheme.shapes.extraLarge
}

enum class AukIconTileSize { Medium, Large }

@Composable
fun AukLeadingIconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: AukIconTileSize = AukIconTileSize.Medium,
    selected: Boolean = false,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    contentDescription: String? = null
) {
    val tileSize = if (size == AukIconTileSize.Large) 64.dp else 44.dp
    val iconSize = if (size == AukIconTileSize.Large) 32.dp else 20.dp
    val settingsStyle = LocalSettingsIconStyle.current
    val shape = settingsStyle?.shape ?: if (size == AukIconTileSize.Large) {
        MaterialTheme.shapes.largeIncreased
    } else {
        MaterialTheme.shapes.medium
    }
    val sectionColors = settingsStyle?.seed?.let { rememberSectionTileColors(it) }
    val resolvedContainer = when {
        containerColor.isSpecified -> containerColor
        selected -> MaterialTheme.colorScheme.primary
        sectionColors != null -> sectionColors.first
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val resolvedContent = when {
        contentColor.isSpecified -> contentColor
        selected -> MaterialTheme.colorScheme.onPrimary
        sectionColors != null -> sectionColors.second
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = modifier.size(tileSize),
        shape = shape,
        color = resolvedContainer,
        contentColor = resolvedContent,
        shadowElevation = AukElevation.Flat
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * A switch turned on in the app's accent, as the header and the icon tiles are. Material's own
 * checked track is primary, which the dark theme lightens to a pale pink next to them.
 */
@Composable
fun aukSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedTrackColor = LocalAccentBarColor.current,
    checkedThumbColor = LocalOnAccentBarColor.current,
    checkedIconColor = LocalAccentBarColor.current,
    checkedBorderColor = LocalAccentBarColor.current
)

@Composable
fun AukExpressiveCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    shape: Shape? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    isCompact: Boolean = false,
    showCards: Boolean? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardsEnabled = showCards ?: aukSurfaceStyle().showCards
    val resolvedShape = shape ?: MaterialTheme.shapes.extraLarge

    val padding = cardVerticalPadding(isCompact)
    val spacing = cardSpacing(isCompact)
    val horizontalPadding = cardHorizontalPadding(isCompact)

    if (cardsEnabled) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = resolvedShape,
            colors = CardDefaults.cardColors(
                containerColor = containerColor,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            // No edge: the card stands out from the background by its own shade alone.
            elevation = CardDefaults.cardElevation(defaultElevation = AukElevation.Flat)
        ) {
            val pressHighlight = rememberRowPressHighlight()
            val density = LocalDensity.current
            Column(
                modifier = Modifier
                    .cardRowPressHighlight(
                        highlight = pressHighlight,
                        color = rowPressedColor(),
                        verticalPadding = with(density) { padding.toPx() },
                        spacing = with(density) { spacing.toPx() }
                    )
                    .padding(horizontal = horizontalPadding, vertical = padding),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                if (title != null || icon != null) {
                    AukSectionHeader(
                        title = title.orEmpty(),
                        icon = icon,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
                CompositionLocalProvider(LocalRowPressHighlight provides pressHighlight) {
                    content()
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (title != null || icon != null) {
                AukSectionHeader(title = title.orEmpty(), icon = icon)
            }
            content()
        }
    }
}

private fun cardVerticalPadding(isCompact: Boolean): Dp = if (isCompact) 12.dp else 16.dp

private fun cardSpacing(isCompact: Boolean): Dp = if (isCompact) 8.dp else 12.dp

// Sides are much tighter than top and bottom on purpose. The screen already
// insets the card and the rows inset their own content, so a symmetric card
// padding was a third margin stacked on the other two, and rows were losing
// a fifth of the screen width to whitespace.
internal fun cardHorizontalPadding(isCompact: Boolean): Dp = if (isCompact) 4.dp else 8.dp

/** True inside an [AukExpressiveCardSegment] drawn as a card, which shows its row's selection itself. */
val LocalSelectionShownByCard = staticCompositionLocalOf { false }

/**
 * One row of an [AukExpressiveCard] split across the items of a lazy list, so a long card is
 * composed row by row as it scrolls in rather than all at once. The rows of a card sit flush
 * against each other and together draw the same card, [isFirst] and [isLast] carrying its ends.
 */
@Composable
fun AukExpressiveCardSegment(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    // A selected row is shown by the card itself, from edge to edge and with the card's own
    // corners when it is the first or last; the row then draws no highlight of its own.
    selected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    if (aukSurfaceStyle().showCards) {
        val shape = MaterialTheme.shapes.extraLarge
        val isEnd = isFirst || isLast
        val selection = MaterialTheme.softAccentColors.selection
        // The space between two rows is shared half and half, so a selected row's fill
        // reaches as far above it as below it.
        val halfSpacing = cardSpacing(isCompact) / 2
        val pressHighlight = rememberRowPressHighlight(halfSpacing)
        val pressedColor = rowPressedColor()
        val fill by animateColorAsState(
            targetValue = if (selected) selection.compositeOver(containerColor) else containerColor,
            animationSpec = AukMotion.colorChange(),
            label = "AukCardSegmentSelection"
        )
        Box(
            modifier = modifier
                .fillMaxWidth()
                .then(
                    if (isEnd) {
                        Modifier.clipToBounds()
                    } else {
                        // A row in the middle of the card shows none of its corners: a plain fill
                        // draws it, rather than a whole rounded card clipped down to it.
                        Modifier
                            .background(fill)
                            .rowPressHighlight(pressHighlight, pressedColor, RectangleShape)
                    }
                )
        ) {
            if (isEnd) {
                // The whole card's background, run on past the edge this row shares with its
                // neighbour so only the end of the card is rounded.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .layout { measurable, constraints ->
                            val overflow = constraints.maxWidth
                            val top = if (isFirst) 0 else overflow
                            val bottom = if (isLast) 0 else overflow
                            val placeable = measurable.measure(
                                Constraints.fixed(constraints.maxWidth, constraints.maxHeight + top + bottom)
                            )
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                placeable.place(0, -top)
                            }
                        }
                        .background(fill, shape)
                        .rowPressHighlight(pressHighlight, pressedColor, shape)
                )
            }
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                LocalSelectionShownByCard provides true,
                LocalRowPressHighlight provides pressHighlight
            ) {
                val endPadding = cardVerticalPadding(isCompact) - halfSpacing
                Column(
                    modifier = Modifier.padding(
                        start = cardHorizontalPadding(isCompact),
                        end = cardHorizontalPadding(isCompact),
                        top = if (isFirst) endPadding else 0.dp,
                        bottom = if (isLast) endPadding else 0.dp
                    ),
                    content = content
                )
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = if (isFirst) 8.dp else 0.dp, bottom = 8.dp),
            content = content
        )
    }
}

@Composable
fun AukDivider(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.outlineVariant,
    visible: Boolean? = null
) {
}

@Composable
fun AukSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
    trailingContent: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            if (title.isNotEmpty()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/** A button that is only its text, written in the accent. */
@Composable
fun AukTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    content: @Composable RowScope.() -> Unit
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.textButtonColors(contentColor = LocalAccentTextColor.current),
        content = content
    )
}

@Composable
fun AukExpressiveButton(
    onClick: () -> Unit,
    icon: ImageVector? = null,
    painter: Painter? = null,
    label: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = 64.dp,
    iconSize: Dp = 24.dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val roundness = LocalCardRoundness.current

    val restCorner = aukCornerDp((size.value * 0.45f).roundToInt(), roundness)
    val pressedCorner = aukCornerDp((size.value * 0.26f).roundToInt(), roundness)
    val cornerRadius by animateCornerDpAsState(
        targetValue = if (isPressed) pressedCorner else restCorner,
        animationSpec = AukMotion.pressFeedback(),
        label = "AukExpressiveButtonCorner"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        // The label belongs to the button: it answers the finger, and names it to a screen reader.
        modifier = modifier
            .clickable(interactionSource, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (label == null && contentDescription != null) this.contentDescription = contentDescription }
    ) {
        Surface(
            modifier = Modifier
                .height(size)
                .widthIn(max = size * 1.3f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(cornerRadius),
            color = containerColor,
            contentColor = contentColor,
            shadowElevation = AukElevation.Flat
        ) {
            Box(
                modifier = Modifier.indication(interactionSource, LocalIndication.current),
                contentAlignment = Alignment.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(iconSize)
                    )
                } else if (painter != null) {
                    Icon(
                        painter = painter,
                        contentDescription = null,
                        modifier = Modifier.size(iconSize),
                        tint = Color.Unspecified
                    )
                }
            }
        }
        if (label != null) {
            Spacer(modifier = Modifier.height(8.dp))
            // A row of four buttons leaves too little width for some labels on one line, or for a long word.
            FittedText(
                text = label,
                style = MaterialTheme.typography.labelMediumEmphasized.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                ),
                minFontSize = ButtonLabelMinFontSize,
                maxLines = 2
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AukListItem(
    headline: String,
    supporting: String? = null,
    supporting2: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    avatarName: String? = null,
    photoUri: String? = null,
    avatarShape: Shape? = null,
    badgeIcon: ImageVector? = null,
    badgeColor: Color? = null,
    headlineColor: Color = Color.Unspecified,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    isCompact: Boolean = false,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selectable: Boolean = false,
    toggled: Boolean? = null,
    role: Role? = null,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    containerColor: Color = Color.Unspecified,
    headlineStyle: TextStyle = AukListItemDefaults.headlineStyle(),
    // Null lets a wrapped line stand rather than clip it, right for a settings row read
    // one at a time; rows repeated many at a time (a contact or call log list) pass an
    // explicit cap instead, where a wrapped outlier would break the list's rhythm.
    headlineMaxLines: Int? = null,
    supportingMaxLines: Int? = null,
    supporting2MaxLines: Int? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable ColumnScope.() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val verticalPadding = if (isCompact) {
        AukListItemDefaults.CompactVerticalPadding
    } else {
        AukListItemDefaults.VerticalPadding
    }
    val horizontalPadding = if (isCompact) {
        AukListItemDefaults.CompactHorizontalPadding
    } else {
        AukListItemDefaults.HorizontalPadding
    }
    val avatarSize = if (isCompact) {
        AukListItemDefaults.CompactAvatarSize
    } else {
        AukListItemDefaults.AvatarSize
    }
    val spacing = if (isCompact) {
        AukListItemDefaults.CompactSpacing
    } else {
        AukListItemDefaults.Spacing
    }

    val targetContainer = when {
        containerColor.isSpecified -> containerColor
        selected && !LocalSelectionShownByCard.current -> MaterialTheme.softAccentColors.selection
        else -> Color.Transparent
    }
    val animatedContainer by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = AukMotion.colorChange(),
        label = "AukListItemContainer"
    )

    val isSelected = selected
    val toggleState = toggled
    val resolvedRole = role ?: if (selectable) Role.Checkbox else Role.Button
    val selectedDescription = stringResource(R.string.content_desc_selected_item)

    val interactionSource = remember { MutableInteractionSource() }
    // Inside a card the press is shown by the card, over the same area as a selection; the row
    // itself then neither ripples nor shrinks.
    val pressHighlight = currentRowPressHighlight()
    val pressForwarder = if (pressHighlight != null) rowPressForwarder(pressHighlight, interactionSource) else Modifier
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressFeedback = isPressed && pressHighlight == null

    val itemScale by animateFloatAsState(
        targetValue = if (pressFeedback) 0.97f else 1f,
        animationSpec = AukMotion.pressFeedback(),
        label = "AukListItemScale"
    )

    val roundness = LocalCardRoundness.current
    val restCorner = aukCornerDp(24, roundness)
    val pressedCorner = aukCornerDp(12, roundness)
    val animatedCornerRadius by animateCornerDpAsState(
        targetValue = if (pressFeedback) pressedCorner else restCorner,
        animationSpec = AukMotion.shapeMorph(),
        label = "AukListItemCorner"
    )

    Surface(
        color = animatedContainer,
        contentColor = if (selected) {
            MaterialTheme.softAccentColors.onSelection
        } else {
            LocalContentColor.current
        },
        shape = RoundedCornerShape(animatedCornerRadius),
        shadowElevation = AukElevation.Flat,
        modifier = modifier
            .then(settingsTargetModifier(headline))
            .fillMaxWidth()
            .then(pressForwarder)
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = if (pressHighlight != null) null else ripple(),
                enabled = enabled,
                onClickLabel = onClickLabel,
                role = resolvedRole,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                this.selected = isSelected
                this.role = resolvedRole
                if (toggleState != null) {
                    this.toggleableState = ToggleableState(toggleState)
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = pressHighlight?.rowSpacing ?: 0.dp)
                .heightIn(min = AukListItemDefaults.MinHeight)
                .padding(horizontal = horizontalPadding, vertical = verticalPadding)
                // A row that can't be used is dimmed as a whole, icon, text and control alike.
                .alpha(if (enabled) 1f else DisabledRowAlpha),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingContent != null) {
                leadingContent()
                Spacer(modifier = Modifier.width(spacing))
            } else if (selected) {
                val checkShape = avatarShape ?: aukAvatarStyle().shape
                Surface(
                    modifier = Modifier.size(avatarSize),
                    shape = checkShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = AukElevation.Flat
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = selectedDescription,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(spacing))
            } else if (avatarName != null || photoUri != null) {
                AukAvatar(
                    name = avatarName ?: "",
                    photoUri = photoUri,
                    badgeIcon = badgeIcon,
                    badgeColor = badgeColor,
                    shape = avatarShape,
                    modifier = Modifier.size(avatarSize)
                )
                Spacer(modifier = Modifier.width(spacing))
            } else if (leadingIcon != null) {
                AukLeadingIconTile(icon = leadingIcon)
                Spacer(modifier = Modifier.width(spacing))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    // Tighter than the style's own line height, which otherwise reads as more
                    // space between a wrapped headline's two lines than between the headline and
                    // the supporting text below it.
                    style = headlineStyle.copy(lineHeight = 20.sp),
                    color = headlineColor,
                    maxLines = headlineMaxLines ?: Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis
                )
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = AukListItemDefaults.supportingStyle(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = supportingMaxLines ?: Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (supporting2 != null) {
                    Text(
                        text = supporting2,
                        style = AukListItemDefaults.metaStyle(),
                        color = LocalAccentTextColor.current,
                        maxLines = supporting2MaxLines ?: Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                supportingContent?.invoke(this)
            }

            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(AukListItemDefaults.TrailingSpacing))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(AukListItemDefaults.TrailingIconSize)
                )
            }
            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(AukListItemDefaults.TrailingSpacing))
                trailingContent()
            }
        }
    }
}

/** The opacity Material gives a disabled control. */
private const val DisabledRowAlpha = 0.38f

@Composable
fun AukSwitchListItem(
    headline: String,
    supporting: String? = null,
    leadingIcon: ImageVector? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    AukListItem(
        headline = headline,
        supporting = supporting,
        leadingIcon = leadingIcon,
        onClick = { onCheckedChange(!checked) },
        modifier = modifier,
        enabled = enabled,
        toggled = checked,
        role = Role.Switch,
        trailingContent = {
            // Left enabled-looking: the row around it already dims it.
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = aukSwitchColors()
            )
        }
    )
}

@Composable
fun AukSelectListItem(
    headline: String,
    supporting: String? = null,
    leadingIcon: ImageVector? = null,
    options: List<Pair<String, Int>>,
    selectedValue: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    preview: (@Composable (Int) -> Unit)? = null,
    optionSupporting: ((Int) -> String)? = null
) {
    var showSelectionScreen by rememberSaveable { mutableStateOf(false) }

    AukListItem(
        headline = headline,
        supporting = supporting,
        leadingIcon = leadingIcon,
        onClick = { showSelectionScreen = true },
        modifier = modifier,
        enabled = enabled,
        trailingContent = {
            if (preview != null) {
                preview(selectedValue)
                Spacer(modifier = Modifier.width(AukListItemDefaults.TrailingSpacing))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.content_desc_select_option),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AukListItemDefaults.TrailingIconSize)
            )
        }
    )

    if (showSelectionScreen) {
        AukSelectionDialog(
            onDismissRequest = { showSelectionScreen = false },
            title = headline,
            icon = leadingIcon,
            items = options,
            itemLabel = { it.first },
            itemSupporting = optionSupporting?.let { describe -> { option -> describe(option.second) } },
            onItemSelected = { onValueChange(it.second) },
            itemPreview = preview?.let { p -> { option -> p(option.second) } },
            isSelected = { it.second == selectedValue }
        )
    }
}

@Composable
fun AukFilterChip(
    label: String,
    selected: Boolean,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    isAllFilter: Boolean = false,
    leadingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    onAccentBar: Boolean = false,
    // For a chip given a width wider than its label: the label is centred in it.
    centeredLabel: Boolean = false
) {
    val roundness = LocalCardRoundness.current
    // A glass header lets its own colour through.
    val accent = LocalHeaderColor.current.takeUnless { it == Color.Transparent } ?: LocalBarBandColor.current
    val onAccent = LocalOnHeaderColor.current
    // On the accent band the usual colours vanish: the selected chip is filled with primary, which
    // is the band itself. Swapped for the band's own pair instead. Plain bars keep the usual ones.
    val chipColors = if (onAccentBar && !LocalPlainBars.current) {
        FilterChipDefaults.filterChipColors(
            containerColor = onAccent.copy(alpha = AccentChipContainerAlpha),
            labelColor = onAccent,
            iconColor = onAccent,
            selectedContainerColor = onAccent,
            selectedLabelColor = readableOn(accent, onAccent),
            selectedLeadingIconColor = readableOn(accent, onAccent)
        )
    } else {
        FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
        )
    }
    FilterChip(
        selected = selected,
        onClick = { onClick(label) },
        label = {
            Text(
                text = label,
                style = if (selected) {
                    MaterialTheme.typography.labelLargeEmphasized
                } else {
                    MaterialTheme.typography.labelLarge
                },
                textAlign = if (centeredLabel) TextAlign.Center else null,
                modifier = if (centeredLabel) Modifier.fillMaxWidth() else Modifier
            )
        },
        shapes = FilterChipDefaults.shapes(
            shape = RoundedCornerShape(aukCornerDp(AukShapeDefaults.BaseLargeIncreased, roundness)),
            selectedShape = RoundedCornerShape(aukCornerDp(AukShapeDefaults.BaseSmall, roundness)),
            pressedShape = RoundedCornerShape(aukCornerDp(AukShapeDefaults.BaseExtraSmall, roundness))
        ),
        modifier = modifier,
        enabled = enabled,
        colors = chipColors,
        leadingIcon = leadingIcon ?: if (isAllFilter) {
            {
                Icon(
                    imageVector = Icons.Default.FilterList,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            null
        },
        border = null,
        elevation = null
    )
}

@Composable
fun AukToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    ToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        shapes = ToggleButtonShapes(
            shape = MaterialTheme.shapes.largeIncreased,
            pressedShape = MaterialTheme.shapes.small,
            checkedShape = MaterialTheme.shapes.extraLarge
        )
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ToggleButtonDefaults.IconSize)
            )
            Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
        }
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * A single colour chip. Circle when idle, cookie shape with a check when it is
 * the current choice.
 */
@Composable
fun AukColorSwatch(
    color: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    size: Dp = AukColorSwatchDefaults.Size,
    icon: ImageVector? = null,
    name: String? = null
) {
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = AukMotion.shapeMorph(),
        label = "AukColorSwatchMorph"
    )
    val shape = rememberAukMorphShape(
        AukMaterialShapes.Circle,
        AukMaterialShapes.Cookie9Sided
    ) { progress }
    val onColor = if (color.luminance() > 0.5f) {
        MaterialTheme.colorScheme.scrim
    } else {
        MaterialTheme.colorScheme.surface
    }
    val selectedDescription = stringResource(R.string.content_desc_selected_item)

    // Idle shows the caller's icon (a stand-in for a non-flat swatch, such as the
    // wallpaper option), selected always shows the check like every other swatch.
    val content: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            if (progress > 0f) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = selectedDescription,
                    modifier = Modifier.size(size * 0.45f * progress)
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(size * 0.5f)
                )
            }
        }
    }

    // A plain colour says nothing to TalkBack without its name.
    val namedModifier = if (name != null) modifier.semantics { contentDescription = name } else modifier
    if (onClick != null) {
        Surface(
            selected = selected,
            onClick = onClick,
            modifier = namedModifier.size(size),
            shape = shape,
            color = color,
            contentColor = onColor,
            shadowElevation = AukElevation.Flat,
            content = content
        )
    } else {
        Surface(
            modifier = namedModifier.size(size),
            shape = shape,
            color = color,
            contentColor = onColor,
            shadowElevation = AukElevation.Flat,
            content = content
        )
    }
}

/**
 * Slider colours for the app. Vivid colours fill the pale containers a slider takes its remaining
 * track from with the accent, which would paint both sides of the thumb alike and hide the value: that
 * side turns neutral instead.
 */
@Composable
fun aukSliderColors(): SliderColors = if (LocalVividColors.current) {
    SliderDefaults.colors(
        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
} else {
    SliderDefaults.colors()
}

/** Settings row for a strength: its [value] at the end of the headline, the slider under the text. */
@Composable
fun AukSliderListItem(
    headline: String,
    supporting: String,
    leadingIcon: ImageVector,
    value: Int,
    max: Int,
    valueLabel: String,
    onValueChange: (Int) -> Unit
) {
    Row(
        modifier = settingsTargetModifier(headline)
            .fillMaxWidth()
            .padding(horizontal = AukListItemDefaults.HorizontalPadding, vertical = AukListItemDefaults.VerticalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AukLeadingIconTile(icon = leadingIcon)
        Spacer(modifier = Modifier.width(AukListItemDefaults.Spacing))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = headline,
                    style = AukListItemDefaults.headlineStyle().copy(lineHeight = 20.sp),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalAccentTextColor.current,
                    modifier = Modifier.padding(start = AukListItemDefaults.TrailingSpacing)
                )
            }
            Text(
                text = supporting,
                style = AukListItemDefaults.supportingStyle(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
            Slider(
                value = value.toFloat(),
                // Called on every move of the thumb: only a new step counts.
                onValueChange = { it.roundToInt().let { step -> if (step != value) onValueChange(step) } },
                valueRange = 0f..max.toFloat(),
                steps = max - 1,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = headline },
                colors = aukSliderColors()
            )
        }
    }
}

object AukColorSwatchDefaults {
    val Size: Dp = 44.dp
    val TrailingSize: Dp = 28.dp
}

/** Settings row for a colour choice: the current colour sits at the end of the row. */
@Composable
fun AukColorListItem(
    headline: String,
    selectedColor: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true
) {
    AukListItem(
        headline = headline,
        supporting = supporting,
        leadingIcon = leadingIcon,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        trailingContent = {
            AukColorSwatch(
                color = selectedColor ?: MaterialTheme.colorScheme.primary,
                selected = false,
                size = AukColorSwatchDefaults.TrailingSize
            )
            Spacer(modifier = Modifier.width(AukListItemDefaults.TrailingSpacing))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.content_desc_select_option),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AukListItemDefaults.TrailingIconSize)
            )
        }
    )
}

/**
 * Settings row for a colour choice whose palette opens in a dialog rather than taking up the
 * screen.
 */
@Composable
fun AukColorSelectListItem(
    headline: String,
    colors: List<Color>,
    selectedColor: Color?,
    onColorSelected: (Color) -> Unit,
    modifier: Modifier = Modifier,
    colorNames: List<String> = emptyList(),
    supporting: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    contentBeforeGrid: (@Composable ColumnScope.(onSelect: () -> Unit) -> Unit)? = null,
    contentAfterGrid: (@Composable ColumnScope.() -> Unit)? = null
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }

    AukColorListItem(
        headline = headline,
        selectedColor = selectedColor,
        onClick = { showPicker = true },
        modifier = modifier,
        supporting = supporting,
        leadingIcon = leadingIcon,
        enabled = enabled
    )

    if (showPicker) {
        AukColorPickerDialog(
            onDismissRequest = { showPicker = false },
            title = headline,
            icon = leadingIcon,
            colors = colors,
            colorNames = colorNames,
            selectedColor = selectedColor,
            onColorSelected = {
                showPicker = false
                onColorSelected(it)
            },
            contentBeforeGrid = contentBeforeGrid,
            contentAfterGrid = contentAfterGrid
        )
    }
}

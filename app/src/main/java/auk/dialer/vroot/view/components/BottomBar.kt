package auk.dialer.vroot.view.components

import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.NavigationItemColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.kyant.backdrop.Backdrop
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Voicemail
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import com.ramcosta.composedestinations.generated.destinations.CallRecordingsScreenDestination
import com.ramcosta.composedestinations.generated.destinations.ContactScreenDestination
import com.ramcosta.composedestinations.generated.destinations.FavoritesScreenDestination
import com.ramcosta.composedestinations.generated.destinations.RecentScreenDestination
import com.ramcosta.composedestinations.generated.destinations.VoicemailListScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject
import kotlin.math.ceil

private val LabelMinFontSize = 8.sp
private val LabelSideMargin = 6.dp
private val LabelMaxFontSize = 12.sp
private val GlassBarInnerMargin = 8.dp
private val GlassLabelSideMargin = 4.dp
private val GlassBarBottomMargin = 8.dp
private val GlassBarCorner = 32.dp

data class NavigationTab(
    val id: Int,
    val route: String,
    val label: String,
    val icon: ImageVector,
    val value: Int
)

@Composable
fun navigationTabLabel(tabId: Int): String = when (tabId) {
    PreferenceManager.TAB_FAVORITES -> stringResource(R.string.nav_favorites)
    PreferenceManager.TAB_CONTACTS -> stringResource(R.string.nav_contacts)
    PreferenceManager.TAB_VOICEMAIL -> stringResource(R.string.nav_voicemail)
    PreferenceManager.TAB_RECORDINGS -> stringResource(R.string.nav_recordings)
    else -> stringResource(R.string.nav_recents)
}

fun navigationTabIcon(tabId: Int): ImageVector = when (tabId) {
    PreferenceManager.TAB_FAVORITES -> Icons.Filled.Star
    PreferenceManager.TAB_CONTACTS -> Icons.Filled.Person
    PreferenceManager.TAB_VOICEMAIL -> Icons.Filled.Voicemail
    PreferenceManager.TAB_RECORDINGS -> Icons.Filled.Mic
    else -> Icons.Filled.History
}

fun navigationTabRoute(tabId: Int): String = when (tabId) {
    PreferenceManager.TAB_FAVORITES -> FavoritesScreenDestination.route
    PreferenceManager.TAB_CONTACTS -> ContactScreenDestination.route
    PreferenceManager.TAB_VOICEMAIL -> VoicemailListScreenDestination.route
    PreferenceManager.TAB_RECORDINGS -> CallRecordingsScreenDestination.route
    else -> RecentScreenDestination.route
}

private fun navigationTabUnselectedIcon(tabId: Int): ImageVector = when (tabId) {
    PreferenceManager.TAB_FAVORITES -> Icons.Outlined.Star
    PreferenceManager.TAB_CONTACTS -> Icons.Outlined.Person
    PreferenceManager.TAB_VOICEMAIL -> Icons.Outlined.Voicemail
    PreferenceManager.TAB_RECORDINGS -> Icons.Outlined.Mic
    else -> Icons.Outlined.History
}

@Composable
fun BottomBar(
    navController: NavController,
    navigator: DestinationsNavigator,
    pagerState: PagerState? = null,
    onPageSelected: ((Int) -> Unit)? = null,
    visibleTabs: List<Int>? = null,
    selectedPage: Int? = null,
    glassBackdrop: Backdrop? = null,
    floating: Boolean = false,
    onDialpadClick: (() -> Unit)? = null,
    selection: (@Composable () -> Unit)? = null
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    BottomBarContent(
        visibleTabs = visibleTabs,
        selectedPage = if (pagerState == null) null else selectedPage ?: pagerState.currentPage,
        isCurrentRoute = { route -> currentDestination?.hierarchy?.any { it.route == route } == true },
        glassBackdrop = glassBackdrop,
        floating = floating,
        onDialpadClick = onDialpadClick,
        selection = selection
    ) { tab ->
        if (onPageSelected != null && pagerState != null) {
            onPageSelected(tab.value)
        } else {
            navController.navigate(tab.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
}

@Composable
internal fun BottomBarContent(
    visibleTabs: List<Int>?,
    selectedPage: Int?,
    glassBackdrop: Backdrop?,
    floating: Boolean,
    onDialpadClick: (() -> Unit)?,
    selection: (@Composable () -> Unit)? = null,
    isCurrentRoute: (String) -> Boolean = { false },
    select: ((NavigationTab) -> Unit)?
) {
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()

    val iconOnly = remember(settingsState) {
        prefs.getBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, false)
    }
    val tabIds = visibleTabs ?: remember(settingsState) { prefs.getVisibleBottomNavTabs() }

    val tabs = tabIds.mapIndexed { index, id ->
        NavigationTab(
            id = id,
            route = navigationTabRoute(id),
            label = navigationTabLabel(id),
            icon = navigationTabIcon(id),
            value = index
        )
    }

    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedTextColorStartIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedIndicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val selected = if (selectedPage != null) tabs.getOrNull(selectedPage) else tabs.firstOrNull { isCurrentRoute(it.route) }

    if (floating) {
        FloatingBottomBar(
            tabs, selected, select, iconOnly, itemColors, glassBackdrop,
            onDialpadClick?.takeIf { PreferenceManager.TAB_RECENTS in tabIds }, selection
        )
        return
    }
    BoxWithConstraints {
        // Every label takes the size the longest one needs to fit its slot, so they stay alike.
        val labelStyle = MaterialTheme.typography.labelMedium
        val textMeasurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val slotWidthPx = with(density) { (maxWidth / tabs.size.coerceAtLeast(1) - LabelSideMargin * 2).toPx() }
        val labelFontSize = remember(tabs, labelStyle, slotWidthPx) {
            val baseSize = if (labelStyle.fontSize.isSpecified) labelStyle.fontSize else LabelMaxFontSize
            val widest = tabs.maxOfOrNull { textMeasurer.measure(it.label, labelStyle, maxLines = 1, softWrap = false).size.width } ?: 0
            val ratio = if (widest > slotWidthPx) slotWidthPx / widest else 1f
            (baseSize.value * ratio).coerceAtLeast(LabelMinFontSize.value).sp
        }

        // The glass bar is narrower than the screen, and its rounded ends keep the outer labels further in.
        val maxLabelWidth = if (glassBackdrop == null) {
            null
        } else {
            val barWidth = maxWidth - (MainPageSideMargin + GlassBarInnerMargin) * 2
            barWidth / tabs.size.coerceAtLeast(1) - GlassLabelSideMargin * 2
        }

        val surface = MaterialTheme.colorScheme.surfaceContainer
        val glass = if (glassBackdrop == null) {
            Modifier
        } else {
            Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = MainPageSideMargin)
                .padding(bottom = GlassBarBottomMargin)
                .glass(glassBackdrop, RoundedCornerShape(GlassBarCorner), glassBarTint(), GlassNeutralAlpha)
                .padding(horizontal = GlassBarInnerMargin)
        }
        BarWithSelection(selection, glass) {
            ShortNavigationBar(
                windowInsets = if (glassBackdrop == null) ShortNavigationBarDefaults.windowInsets else WindowInsets(0),
                containerColor = if (glassBackdrop == null) surface else Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                tabs.forEach { tab ->
                    NavigationItem(tab, tab == selected, select, iconOnly, itemColors, labelFontSize, maxLabelWidth = maxLabelWidth)
                }
            }
        }
    }
}

@Composable
private fun NavigationItem(
    tab: NavigationTab,
    isSelected: Boolean,
    select: ((NavigationTab) -> Unit)?,
    iconOnly: Boolean,
    itemColors: NavigationItemColors,
    labelFontSize: TextUnit,
    modifier: Modifier = Modifier,
    maxLabelWidth: Dp? = null
) {
    ShortNavigationBarItem(
        modifier = modifier,
        selected = isSelected,
        onClick = { select?.invoke(tab) },
        icon = {
            Icon(
                imageVector = if (isSelected) tab.icon else navigationTabUnselectedIcon(tab.id),
                contentDescription = if (iconOnly) tab.label else null
            )
        },
        label = if (iconOnly) null else ({
            // Even at the smallest size, a long label may not fit a narrow slot with large
            // text: it then ends in an ellipsis rather than being cut off mid letter.
            Text(
                text = tab.label,
                modifier = if (maxLabelWidth == null) Modifier else Modifier.widthIn(max = maxLabelWidth),
                fontSize = labelFontSize,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }),
        colors = itemColors
    )
}

private val DialpadSize = 56.dp
private val DialpadGap = 8.dp

@Composable
internal fun DialpadButton(onClick: () -> Unit) = DockButton(false, onClick)

@Composable
private fun DockButton(clear: Boolean, onClick: () -> Unit) {
    AukFloatingActionButton(
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(20.dp)
    ) {
        if (clear) Icon(Icons.Default.Close, stringResource(R.string.action_clear_selection))
        else Icon(Icons.Default.Dialpad, stringResource(R.string.content_desc_dialpad))
    }
}

// Use the spare space before deciding to scroll. With overflow, leave part of another tab visible.
internal fun tabWidths(viewport: Int, needs: List<Int>, minimum: Int): List<Int> {
    if (needs.size <= 1) return needs.map { viewport }
    val spare = viewport - needs.sum()
    if (spare >= 0) {
        return needs.mapIndexed { index, need ->
            need + spare / needs.size + if (index < spare % needs.size) 1 else 0
        }
    }
    // End the viewport at the centre of an icon. A sliver of empty padding gives no cue.
    val whole = ((2 * viewport / needs.max() - 1) / 2).coerceAtLeast(1)
    val slot = (viewport * 2 / (2 * whole + 1)).coerceIn(minimum.coerceAtMost(viewport), viewport)
    // Keep words that fit intact. For a label wider than the screen, leave the next icon in sight.
    return needs.map { if (it > viewport) slot else maxOf(slot, it) }
}

// A viewport can end between two icons. Draw in the gutter, outside the scrolling hit targets.
@Composable
internal fun Modifier.scrollableBar(state: ScrollState, fade: Boolean = false): Modifier {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    if (fade) return drawWithCache {
        // Keep the fade in the gutter so a full-width label stays readable, even on glass.
        val width = GlassBarInnerMargin.toPx()
        val edge = Size(width, size.height)
        val shade = ink.copy(alpha = 0.22f)
        val left = Brush.horizontalGradient(listOf(Color.Transparent, shade), -width, 0f)
        val right = Brush.horizontalGradient(listOf(shade, Color.Transparent), size.width, size.width + width)
        val rtl = layoutDirection == LayoutDirection.Rtl
        onDrawBehind {
            val moreLeft = if (rtl) state.canScrollForward else state.canScrollBackward
            val moreRight = if (rtl) state.canScrollBackward else state.canScrollForward
            if (moreLeft) drawRect(left, Offset(-width, 0f), edge)
            if (moreRight) drawRect(right, Offset(size.width, 0f), edge)
        }
    }.horizontalScroll(state)
    return drawBehind {
        fun cue(right: Boolean) {
            val dx = if (right) 4.dp.toPx() else -4.dp.toPx()
            val tip = Offset(if (right) size.width + dx * 1.5f else dx * 1.5f, center.y)
            drawLine(ink, tip, tip - Offset(dx, dx), 1.5.dp.toPx())
            drawLine(ink, tip, tip - Offset(dx, -dx), 1.5.dp.toPx())
        }
        val rtl = layoutDirection == LayoutDirection.Rtl
        if (state.canScrollForward) cue(!rtl)
        if (state.canScrollBackward) cue(rtl)
    }.horizontalScroll(state)
}

// ScrollState and Row both count from the logical start, including in RTL.
internal fun tabOffset(widths: List<Int>, viewport: Int, current: Int, page: Int): Int {
    val start = (0 until page).sumOf { widths[it] }
    val end = start + widths[page]
    return current.coerceIn(end - viewport, start).coerceIn(0, (widths.sum() - viewport).coerceAtLeast(0))
}

@Composable
private fun FloatingBottomBar(
    tabs: List<NavigationTab>,
    selected: NavigationTab?,
    select: ((NavigationTab) -> Unit)?,
    iconOnly: Boolean,
    colors: NavigationItemColors,
    backdrop: Backdrop?,
    onDialpadClick: (() -> Unit)?,
    selection: (@Composable () -> Unit)?
) {
    val panel = if (onDialpadClick == null) SelectionPanel.Floating else SelectionPanel.Split
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        BarWithSelection(
            selection,
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = MainPageSideMargin, vertical = GlassBarBottomMargin),
            panel
        ) {
            FloatingBarRow(onDialpadClick, selecting = false) {
                FloatingTabs(tabs, selected, select, iconOnly, colors)
            }
        }
    }
}

@Composable
internal fun FloatingBarRow(onButtonClick: (() -> Unit)?, selecting: Boolean, content: @Composable () -> Unit) {
    val direction = LocalLayoutDirection.current
    val backdrop = LocalGlassBackdrop.current
    val shape = RoundedCornerShape(GlassBarCorner)
    val panel = if (backdrop == null) {
        Modifier.background(MaterialTheme.colorScheme.surfaceContainer, shape)
    } else {
        Modifier.glass(backdrop, shape, glassBarTint(), GlassNeutralAlpha)
    }
    val button: @Composable () -> Unit = {
        if (onButtonClick != null) {
            Box(Modifier.size(DialpadSize), propagateMinConstraints = true) {
                DockButton(selecting, onButtonClick)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DialpadGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (direction == LayoutDirection.Rtl) button()
        Box(
            Modifier.weight(1f).then(if (selecting) Modifier.fillMaxHeight() else Modifier)
                .then(panel).clip(shape).pointerInput(Unit) {}.padding(horizontal = GlassBarInnerMargin),
            contentAlignment = Alignment.Center
        ) { content() }
        if (direction == LayoutDirection.Ltr) button()
    }
}

@Composable
private fun FloatingTabs(
    tabs: List<NavigationTab>,
    selected: NavigationTab?,
    select: ((NavigationTab) -> Unit)?,
    iconOnly: Boolean,
    colors: NavigationItemColors
) {
    val direction = LocalLayoutDirection.current
    BoxWithConstraints {
        val viewport = constraints.maxWidth
        val style = MaterialTheme.typography.labelMedium
        val measurer = if (iconOnly) null else rememberTextMeasurer()
        val density = LocalDensity.current
        val target = LocalMinimumInteractiveComponentSize.current
        // The icon and its two 16 dp margins need at least 56 dp.
        val minimum = with(density) { maxOf(56.dp, if (target.isSpecified) target else 0.dp).roundToPx() }
        val needs = remember(tabs, style, measurer, density, minimum) {
            val margin = with(density) { ceil(GlassLabelSideMargin.toPx()).toInt() }
            tabs.map { tab ->
                val label = measurer?.measure(tab.label, style, maxLines = 1, softWrap = false)
                maxOf(minimum, (label?.size?.width ?: 0) + 2 * margin)
            }
        }
        val widths = remember(viewport, needs, minimum) { tabWidths(viewport, needs, minimum) }
        val scroll = rememberScrollState()
        val overflow = widths.sum() > viewport
        val fade = overflow && needs.any { it >= viewport }
        // A drag must not trigger this again while the same page is selected.
        LaunchedEffect(selected, tabs, widths, viewport, direction) {
            if (overflow && selected != null) {
                snapshotFlow { scroll.maxValue }.first { it == widths.sum() - viewport }
                val offset = tabOffset(widths, viewport, scroll.value, selected.value)
                if (offset != scroll.value) scroll.scrollTo(offset)
            }
        }
        Row(
            Modifier.heightIn(min = 64.dp).selectableGroup()
                .then(if (overflow) Modifier.scrollableBar(scroll, fade) else Modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val width = with(density) { widths[index].toDp() }
                NavigationItem(
                    tab, tab == selected, select, iconOnly, colors, style.fontSize,
                    maxLabelWidth = (width - GlassLabelSideMargin * 2).coerceAtLeast(0.dp),
                    modifier = Modifier.width(width)
                )
            }
        }
    }
}

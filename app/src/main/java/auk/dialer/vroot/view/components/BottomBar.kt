package auk.dialer.vroot.view.components

import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.horizontalScroll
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
    // Told how far the top of the split bar's dialpad button is from the bottom of the bar.
    onDialpadTop: ((Int) -> Unit)? = null,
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
        onDialpadTop = onDialpadTop,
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
    onDialpadTop: ((Int) -> Unit)? = null,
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
            onDialpadClick?.takeIf { PreferenceManager.TAB_RECENTS in tabIds }, onDialpadTop, selection
        )
        return
    }
    BoxWithConstraints {
        val labelFontSize = rememberLabelSize(tabs, maxWidth / tabs.size.coerceAtLeast(1))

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

/** Every label takes the size the longest one needs to fit its [slot], so they stay alike. */
@Composable
private fun rememberLabelSize(tabs: List<NavigationTab>, slot: Dp): TextUnit {
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val room = with(LocalDensity.current) { (slot - LabelSideMargin * 2).toPx() }
    return remember(tabs, style, room) {
        val baseSize = if (style.fontSize.isSpecified) style.fontSize else LabelMaxFontSize
        val widest = tabs.maxOfOrNull { measurer.measure(it.label, style, maxLines = 1, softWrap = false).size.width } ?: 0
        val ratio = if (widest > room) room / widest else 1f
        (baseSize.value * ratio).coerceAtLeast(LabelMinFontSize.value).sp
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
private val DialpadShape = RoundedCornerShape(20.dp)

/** The icon's pill, which has no room to spare in a narrower tab. */
private val TabMinWidth = 56.dp

/** How much of the next tab shows beside the one selected, past the fade. */
private val TabPeek = 40.dp
private val BarFade = 24.dp

@Composable
internal fun DialpadButton(onClick: () -> Unit) = DockButton(false, onClick)

@Composable
private fun DockButton(clear: Boolean, onClick: () -> Unit) {
    AukFloatingActionButton(
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = DialpadShape
    ) {
        if (clear) Icon(Icons.Default.Close, stringResource(R.string.action_clear_selection))
        else Icon(Icons.Default.Dialpad, stringResource(R.string.content_desc_dialpad))
    }
}

/** The room of each tab, alike for all: the bar scrolls once they would be narrower than [minimum]. */
internal fun tabSlot(viewport: Int, tabs: Int, minimum: Int): Int = maxOf(viewport / tabs.coerceAtLeast(1), minimum)

/**
 * Where the bar scrolls to for [page] to show whole, with [peek] of the tab on either side, moving no
 * further than it has to. Counted from the reading side, as [ScrollState] does.
 */
internal fun tabOffset(slot: Int, tabs: Int, viewport: Int, current: Int, page: Int, peek: Int): Int {
    val start = slot * page
    val room = peek.coerceIn(0, ((viewport - slot) / 2).coerceAtLeast(0))
    val furthest = start - room
    return current.coerceIn(minOf(start + slot + room - viewport, furthest), furthest).coerceIn(0, (slot * tabs - viewport).coerceAtLeast(0))
}

/** Scrolls sideways what a floating bar has no room for, faded where it is cut. */
@Composable
internal fun Modifier.scrollableBar(scroll: ScrollState): Modifier =
    fadingEdges(scroll, BarFade, Orientation.Horizontal).horizontalScroll(scroll)

@Composable
private fun FloatingBottomBar(
    tabs: List<NavigationTab>,
    selected: NavigationTab?,
    select: ((NavigationTab) -> Unit)?,
    iconOnly: Boolean,
    colors: NavigationItemColors,
    backdrop: Backdrop?,
    onDialpadClick: (() -> Unit)?,
    onDialpadTop: ((Int) -> Unit)?,
    selection: (@Composable () -> Unit)?
) {
    val bar = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val panel = if (onDialpadClick == null) SelectionPanel.Floating else SelectionPanel.Split
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        BarWithSelection(
            selection,
            Modifier.onPlaced { bar[0] = it }.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = MainPageSideMargin, vertical = GlassBarBottomMargin),
            panel
        ) {
            FloatingBarRow(
                onDialpadClick,
                selecting = false,
                onButtonPlaced = { button ->
                    bar[0]?.takeIf { it.isAttached }?.let { whole ->
                        onDialpadTop?.invoke(whole.size.height - whole.localPositionOf(button, Offset.Zero).y.roundToInt())
                    }
                }
            ) {
                FloatingTabs(tabs, selected, select, iconOnly, colors)
            }
        }
    }
}

@Composable
internal fun FloatingBarRow(
    onButtonClick: (() -> Unit)?,
    selecting: Boolean,
    onButtonPlaced: (LayoutCoordinates) -> Unit = {},
    content: @Composable () -> Unit
) {
    val direction = LocalLayoutDirection.current
    val backdrop = LocalGlassBackdrop.current
    val shape = RoundedCornerShape(GlassBarCorner)
    val color = if (backdrop == null) MaterialTheme.colorScheme.surfaceContainerHigh else glassBarTint()
    val button: @Composable () -> Unit = {
        if (onButtonClick != null) {
            Box(
                Modifier.onGloballyPositioned(onButtonPlaced).size(DialpadSize).floatingShadow(backdrop, DialpadShape),
                propagateMinConstraints = true
            ) {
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
                .floatingShadow(backdrop, shape).glassOr(backdrop, shape, color, GlassNeutralAlpha)
                .clip(shape).pointerInput(Unit) {}.padding(horizontal = GlassBarInnerMargin),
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
    val density = LocalDensity.current
    BoxWithConstraints {
        val viewport = constraints.maxWidth
        val slot = tabSlot(viewport, tabs.size, with(density) { TabMinWidth.roundToPx() })
        val slotWidth = with(density) { slot.toDp() }
        val labelFontSize = rememberLabelSize(tabs, slotWidth)
        val scroll = rememberScrollState()
        val overflow = slot * tabs.size > viewport
        var placed by remember { mutableStateOf(false) }
        // A drag must not trigger this again while the same page is selected.
        LaunchedEffect(selected, tabs, slot, viewport, direction) {
            if (overflow && selected != null) {
                snapshotFlow { scroll.maxValue }.first { it == slot * tabs.size - viewport }
                val offset = tabOffset(slot, tabs.size, viewport, scroll.value, selected.value, with(density) { TabPeek.roundToPx() })
                if (placed) scroll.animateScrollTo(offset) else scroll.scrollTo(offset)
            }
            placed = true
        }
        Row(
            Modifier.heightIn(min = 64.dp).selectableGroup().scrollableBar(scroll),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                NavigationItem(
                    tab, tab == selected, select, iconOnly, colors, labelFontSize,
                    maxLabelWidth = slotWidth - GlassLabelSideMargin * 2,
                    modifier = Modifier.width(slotWidth)
                )
            }
        }
    }
}

package auk.dialer.vroot.view.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.NavigationItemColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.requestFocus
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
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
    onDialpadClick: (() -> Unit)? = null
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    BottomBarContent(
        visibleTabs = visibleTabs,
        selectedPage = if (pagerState == null) null else selectedPage ?: pagerState.currentPage,
        isCurrentRoute = { route -> currentDestination?.hierarchy?.any { it.route == route } == true },
        glassBackdrop = glassBackdrop,
        floating = floating,
        onDialpadClick = onDialpadClick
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
    onOverflowChange: ((Boolean) -> Unit)? = null,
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

    BoxWithConstraints {
    if (floating) {
        FloatingBottomBar(
            constraints.maxWidth, tabs, selected, select, iconOnly, itemColors, glassBackdrop,
            onDialpadClick?.takeIf { PreferenceManager.TAB_RECENTS in tabIds }, onOverflowChange
        )
        return@BoxWithConstraints
    }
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
    ShortNavigationBar(
        modifier = glass,
        windowInsets = if (glassBackdrop == null) ShortNavigationBarDefaults.windowInsets else WindowInsets(0),
        containerColor = if (glassBackdrop == null) surface else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        tabs.forEach { tab ->
            NavigationItem(tab, tab == selected, select, iconOnly, itemColors, labelFontSize, maxLabelWidth)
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
    maxLabelWidth: Dp? = null
) {
    ShortNavigationBarItem(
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
internal fun DialpadButton(onClick: () -> Unit) {
    AukFloatingActionButton(
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(20.dp)
    ) {
        Icon(Icons.Default.Dialpad, stringResource(R.string.content_desc_dialpad))
    }
}

internal data class FloatingNavFit(val direct: Int, val slot: Int, val stacked: Boolean) {
    fun overflowSelection(selected: NavigationTab?): NavigationTab? = selected?.takeIf { it.value >= direct }
}

// Keep the chosen page out of the calculation: picking a tab must never move the others.
internal fun floatingNavFit(innerWidth: Int, button: Int, needs: List<Int>, more: Int): FloatingNavFit {
    val width = innerWidth - button
    for (count in needs.size downTo 1) {
        val overflow = count < needs.size
        val slot = width / (if (overflow) count + 1 else count)
        if (overflow && more > slot) continue
        if ((0 until count).all { needs[it] <= slot }) return FloatingNavFit(count, slot, false)
    }
    val stacked = button > 0 && width < more
    return FloatingNavFit(0, if (stacked) innerWidth else width, stacked)
}

@Composable
private fun FloatingBottomBar(
    width: Int,
    tabs: List<NavigationTab>,
    selected: NavigationTab?,
    select: ((NavigationTab) -> Unit)?,
    iconOnly: Boolean,
    colors: NavigationItemColors,
    backdrop: Backdrop?,
    onDialpadClick: (() -> Unit)?,
    onOverflowChange: ((Boolean) -> Unit)?
) {
    val more = stringResource(R.string.nav_more)
    val style = MaterialTheme.typography.labelMedium
    val measurer = if (iconOnly) null else rememberTextMeasurer()
    val density = LocalDensity.current
    val target = LocalMinimumInteractiveComponentSize.current
    // ShortNavigationBarItem measures its 24 dp icon inside 16 dp on each side, even without a label.
    val minimum = with(density) {
        maxOf(48.dp.roundToPx(), if (target.isSpecified) target.roundToPx() else 0, 24.dp.roundToPx() + 32.dp.roundToPx())
    }
    val needs = remember(tabs, more, style, measurer, density, minimum) {
        val sideMargin = with(density) { ceil(GlassLabelSideMargin.toPx()).toInt() }
        // Material uses the same labelMedium for both states.
        (tabs.map { it.label } + more).map { label ->
            val text = measurer?.measure(label, style, maxLines = 1, softWrap = false)?.size?.width ?: 0
            maxOf(minimum, text + 2 * sideMargin)
        }
    }
    val innerWidth = with(density) {
        width - 2 * (MainPageSideMargin.roundToPx() + GlassBarInnerMargin.roundToPx())
    }
    val button = if (onDialpadClick == null) 0 else with(density) {
        DialpadSize.roundToPx() + DialpadGap.roundToPx()
    }
    val fit = remember(innerWidth, button, needs) {
        floatingNavFit(innerWidth, button, needs.dropLast(1), needs.last())
    }
    val direct = fit.direct
    val overflow = direct < tabs.size
    var choosing by remember(tabs, iconOnly, direct, onDialpadClick != null) { mutableStateOf(false) }
    if (onOverflowChange != null) SideEffect { onOverflowChange(overflow) }

    val shape = RoundedCornerShape(GlassBarCorner)
    val panel = if (backdrop == null) {
        Modifier.background(MaterialTheme.colorScheme.surfaceContainer, shape)
    } else {
        Modifier.glass(backdrop, shape, glassBarTint(), GlassNeutralAlpha)
    }
    val dialpad: @Composable () -> Unit = {
        if (onDialpadClick != null) {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                Box(Modifier.size(DialpadSize), propagateMinConstraints = true) { DialpadButton(onDialpadClick) }
            }
        }
    }
    Column(
        Modifier.windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = MainPageSideMargin).padding(bottom = GlassBarBottomMargin),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(DialpadGap)
    ) {
        if (fit.stacked) dialpad()
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DialpadGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f).then(panel).padding(horizontal = GlassBarInnerMargin),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (direct > 0) {
                    ShortNavigationBar(
                        modifier = Modifier.weight(1f, fill = false),
                        windowInsets = WindowInsets(0),
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        for (index in 0 until direct) {
                            val tab = tabs[index]
                            NavigationItem(tab, tab == selected, select, iconOnly, colors, style.fontSize)
                        }
                    }
                }
                // Outside the selectable group. Leave the entire width to the chooser if no prefix fits.
                if (overflow) {
                    val current = fit.overflowSelection(selected)
                    val slot = if (direct == 0) Modifier.fillMaxWidth() else {
                        Modifier.width(with(density) { fit.slot.toDp() })
                    }
                    val showTabs = stringResource(R.string.nav_show_all_tabs)
                    val openChooser = { if (select != null) choosing = true }
                    val focus = remember { FocusRequester() }
                    var hasFocus by remember { mutableStateOf(false) }
                    ShortNavigationBarItem(
                        modifier = slot.heightIn(min = 64.dp)
                            .focusRequester(focus)
                            .onFocusChanged { hasFocus = it.isFocused }
                            // Keep the indicator, but expose a dialog button instead of a checkable tab.
                            .clearAndSetSemantics {
                                role = Role.Button
                                contentDescription = more
                                if (current != null) stateDescription = current.label
                                focused = hasFocus
                                requestFocus { focus.requestFocus() }
                                onClick(label = showTabs) {
                                    openChooser()
                                    true
                                }
                            },
                        selected = current != null,
                        onClick = openChooser,
                        icon = { Icon(Icons.Default.MoreHoriz, contentDescription = null) },
                        label = if (iconOnly) null else ({ Text(more, style = style) }),
                        colors = colors
                    )
                }
            }
            if (!fit.stacked && onDialpadClick != null) dialpad()
        }
    }
    if (choosing && select != null) {
        AukSelectionDialog(
            onDismissRequest = { choosing = false },
            title = more,
            items = tabs,
            itemLabel = { it.label },
            itemIcon = if (with(density) { width.toDp() } >= 360.dp) ({ it.icon }) else null,
            isSelected = { it == selected },
            onItemSelected = select
        )
    }
}

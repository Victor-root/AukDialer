package auk.dialer.vroot.view.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Voicemail
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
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

internal fun floatingNavVisibleTabCount(tabCount: Int, dockWidthDp: Float, iconOnly: Boolean): Int {
    val minSlotWidth = if (iconOnly) 48 else 56
    val slots = (dockWidthDp / minSlotWidth).toInt().coerceAtLeast(1)
    // Reserve a slot for More when some tabs need the menu.
    return if (tabCount <= slots) tabCount else slots - 1
}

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
    floating: Boolean = false,
    onDialpadClick: (() -> Unit)? = null,
    selectedPage: Int? = null
) {
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()

    val iconOnly = remember(settingsState) {
        prefs.getBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, false)
    }
    val storedTabs = remember(settingsState) { prefs.getVisibleBottomNavTabs() }
    val tabIds = visibleTabs ?: storedTabs

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val selectedTab = if (pagerState != null) {
        tabIds.getOrNull(selectedPage ?: pagerState.currentPage)
    } else {
        tabIds.firstOrNull { id ->
            currentDestination?.hierarchy?.any { it.route == navigationTabRoute(id) } == true
        }
    }

    MainNavigationBar(
        tabIds = tabIds,
        selectedTab = selectedTab,
        iconOnly = iconOnly,
        floating = floating,
        onDialpadClick = onDialpadClick,
        onTabSelected = { id ->
            if (onPageSelected != null && pagerState != null) {
                onPageSelected(tabIds.indexOf(id))
            } else {
                navController.navigate(navigationTabRoute(id)) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    )
}

@Composable
internal fun MainNavigationBar(
    tabIds: List<Int>,
    selectedTab: Int?,
    iconOnly: Boolean,
    floating: Boolean,
    onDialpadClick: (() -> Unit)?,
    onTabSelected: (Int) -> Unit,
    windowInsets: WindowInsets = ShortNavigationBarDefaults.windowInsets
) {
    if (floating) {
        FloatingSplitDock(tabIds, selectedTab, iconOnly, onDialpadClick, onTabSelected)
        return
    }

    val labels = tabIds.map { navigationTabLabel(it) }
    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        selectedIndicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    BoxWithConstraints {
        // Fit the longest label so all labels keep the same size.
        val labelStyle = MaterialTheme.typography.labelMedium
        val textMeasurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val slotWidthPx = with(density) {
            (maxWidth / tabIds.size.coerceAtLeast(1) - LabelSideMargin * 2).toPx()
        }
        val labelFontSize = remember(labels, labelStyle, slotWidthPx, textMeasurer) {
            val baseSize = if (labelStyle.fontSize.isSpecified) labelStyle.fontSize else LabelMaxFontSize
            val widest = labels.maxOfOrNull {
                textMeasurer.measure(it, labelStyle, maxLines = 1, softWrap = false).size.width
            } ?: 0
            val ratio = if (widest > slotWidthPx) slotWidthPx / widest else 1f
            (baseSize.value * ratio).coerceAtLeast(LabelMinFontSize.value).sp
        }

        ShortNavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            windowInsets = windowInsets
        ) {
            tabIds.forEachIndexed { index, id ->
                val isSelected = id == selectedTab
                val label = labels[index]
                ShortNavigationBarItem(
                    selected = isSelected,
                    onClick = { onTabSelected(id) },
                    icon = {
                        Icon(
                            imageVector = if (isSelected) navigationTabIcon(id) else navigationTabUnselectedIcon(id),
                            contentDescription = if (iconOnly) label else null
                        )
                    },
                    label = if (iconOnly) null else ({
                        Text(
                            text = label,
                            fontSize = labelFontSize,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }),
                    colors = itemColors
                )
            }
        }
    }
}

@Composable
private fun FloatingSplitDock(
    tabIds: List<Int>,
    selectedTab: Int?,
    iconOnly: Boolean,
    onDialpadClick: (() -> Unit)?,
    onTabSelected: (Int) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val margin = ((maxWidth - 280.dp) / 2).coerceIn(4.dp, 16.dp)
        val gap = if (maxWidth < 360.dp) 8.dp else 12.dp
        val dockHeight = if (iconOnly) 56.dp else {
            40.dp + with(LocalDensity.current) {
                MaterialTheme.typography.labelMedium.lineHeight.toDp()
            }.coerceAtLeast(16.dp)
        }
        val shape = MaterialTheme.shapes.large
        Row(
            modifier = Modifier
                .padding(horizontal = margin, vertical = 8.dp)
                .height(dockHeight)
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                BoxWithConstraints {
                    val visibleCount = floatingNavVisibleTabCount(tabIds.size, maxWidth.value, iconOnly)
                    Row(Modifier.fillMaxWidth().selectableGroup()) {
                        tabIds.take(visibleCount).forEach { id ->
                            val isSelected = id == selectedTab
                            DockItem(
                                label = navigationTabLabel(id),
                                icon = if (isSelected) navigationTabIcon(id) else navigationTabUnselectedIcon(id),
                                isSelected = isSelected,
                                iconOnly = iconOnly,
                                modifier = Modifier.weight(1f),
                                onClick = { onTabSelected(id) }
                            )
                        }
                        if (visibleCount < tabIds.size) {
                            val overflow = tabIds.drop(visibleCount)
                            var expanded by remember { mutableStateOf(false) }
                            Box(Modifier.weight(1f)) {
                                DockItem(
                                    label = stringResource(R.string.nav_more_tabs),
                                    icon = Icons.Filled.MoreHoriz,
                                    isSelected = selectedTab in overflow,
                                    iconOnly = iconOnly,
                                    modifier = Modifier.fillMaxWidth(),
                                    role = Role.Button,
                                    onClick = { expanded = true }
                                )
                                DropdownMenu(
                                    expanded = expanded,
                                    onDismissRequest = { expanded = false },
                                    shape = shape,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shadowElevation = 0.dp
                                ) {
                                    overflow.forEach { id ->
                                        val isSelected = id == selectedTab
                                        val highlight = if (isSelected) {
                                            Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
                                        } else {
                                            Modifier
                                        }
                                        DropdownMenuItem(
                                            modifier = highlight.semantics { selected = isSelected },
                                            text = { Text(navigationTabLabel(id)) },
                                            leadingIcon = { Icon(navigationTabIcon(id), contentDescription = null) },
                                            colors = if (isSelected) {
                                                MenuDefaults.itemColors(
                                                    textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    leadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                )
                                            } else {
                                                MenuDefaults.itemColors()
                                            },
                                            onClick = {
                                                expanded = false
                                                onTabSelected(id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (onDialpadClick != null) {
                MainDialpadButton(
                    onClick = onDialpadClick,
                    modifier = Modifier.width(56.dp).fillMaxHeight(),
                    shape = shape
                )
            }
        }
    }
}

@Composable
private fun DockItem(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    iconOnly: Boolean,
    modifier: Modifier,
    role: Role = Role.Tab,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val indicatorShape = MaterialTheme.shapes.extraLarge
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(indicatorShape)
            .selectable(selected = isSelected, role = role, onClick = onClick)
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val iconWidth = if (iconOnly) 44.dp else 42.dp
        val iconHeight = if (iconOnly) 40.dp else 28.dp
        Box(
            modifier = Modifier
                .size(width = iconWidth, height = iconHeight)
                .then(if (isSelected) Modifier.background(scheme.secondaryContainer, indicatorShape) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = if (iconOnly) label else null,
                tint = if (isSelected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
            )
        }
        if (!iconOnly) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun MainDialpadButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp)
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = shape,
        elevation = FloatingActionButtonDefaults.elevation(0.dp)
    ) {
        Icon(Icons.Filled.Dialpad, stringResource(R.string.content_desc_dialpad))
    }
}

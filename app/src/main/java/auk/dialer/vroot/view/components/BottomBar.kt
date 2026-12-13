package auk.dialer.vroot.view.components

import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.kyant.backdrop.Backdrop
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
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
private const val LabelSizeStep = 0.25f
private val GlassBarSideMargin = 12.dp
private val GlassBarBottomMargin = 8.dp
private val GlassBarCorner = 32.dp
private val GlassBarMinHeight = 64.dp
// A tab never gets narrower than its indicator.
private val GlassItemMinWidth = 56.dp
// The room each label keeps around it, and the largest it grows to in the floating bar.
private val GlassLabelPadding = 16.dp
private val GlassLabelMaxFontSize = 10.sp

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
    glassBackdrop: Backdrop? = null
) {
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()

    val iconOnly = remember(settingsState) {
        prefs.getBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, false)
    }
    val storedTabs = remember(settingsState) { prefs.getVisibleBottomNavTabs() }
    val tabIds = visibleTabs ?: storedTabs

    val tabs = tabIds.mapIndexed { index, id ->
        NavigationTab(
            id = id,
            route = navigationTabRoute(id),
            label = navigationTabLabel(id),
            icon = navigationTabIcon(id),
            value = index
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedTextColorStartIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedIndicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val tabItem: @Composable (NavigationTab, Modifier, TextUnit) -> Unit = { tab, modifier, labelFontSize ->
        val isSelected = if (pagerState != null) {
            (selectedPage ?: pagerState.currentPage) == tab.value
        } else {
            currentDestination?.hierarchy?.any { it.route == tab.route } == true
        }

        ShortNavigationBarItem(
            selected = isSelected,
            onClick = {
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
            },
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
                    fontSize = labelFontSize,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }),
            modifier = modifier,
            colors = itemColors
        )
    }

    BoxWithConstraints {
    val labelStyle = MaterialTheme.typography.labelMedium
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseSize = if (labelStyle.fontSize.isSpecified) labelStyle.fontSize.value else LabelMaxFontSize.value
    val labelWidths = remember(tabs, labelStyle) {
        tabs.map { textMeasurer.measure(it.label, labelStyle, maxLines = 1, softWrap = false).size.width }
    }
    val surface = MaterialTheme.colorScheme.surfaceContainer

    if (glassBackdrop == null) {
        // Every label takes the size the longest one needs to fit its slot, so they stay alike.
        val slotWidthPx = with(density) { (maxWidth / tabs.size.coerceAtLeast(1) - LabelSideMargin * 2).toPx() }
        val labelFontSize = remember(labelWidths, slotWidthPx) {
            val widest = labelWidths.maxOrNull() ?: 0
            val ratio = if (widest > slotWidthPx) slotWidthPx / widest else 1f
            (baseSize * ratio).coerceAtLeast(LabelMinFontSize.value).sp
        }
        ShortNavigationBar(
            containerColor = surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            tabs.forEach { tabItem(it, Modifier, labelFontSize) }
        }
    } else {
        // The floating bar is narrower than the screen by its margins, and gives each tab the width
        // its label needs rather than the same to all: one long label then no longer squeezes the
        // others, or ends against the bar's edge.
        val barWidthPx = with(density) { (maxWidth - GlassBarSideMargin * 2).toPx() }
        val minItemPx = with(density) { GlassItemMinWidth.toPx() }
        val paddingPx = with(density) { GlassLabelPadding.toPx() }
        val fit = remember(labelWidths, barWidthPx, iconOnly) {
            if (iconOnly) {
                GlassLabelFit(minOf(baseSize, GlassLabelMaxFontSize.value).sp, List(labelWidths.size) { 1f })
            } else {
                fitInWeightedSlots(labelWidths, baseSize, barWidthPx, minItemPx, paddingPx)
            }
        }
        Row(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = GlassBarSideMargin)
                .padding(bottom = GlassBarBottomMargin)
                .glass(glassBackdrop, RoundedCornerShape(GlassBarCorner), surface, GlassNeutralAlpha)
                .defaultMinSize(minHeight = GlassBarMinHeight)
                .height(IntrinsicSize.Max)
        ) {
            tabs.forEachIndexed { index, tab ->
                tabItem(tab, Modifier.weight(fit.weights[index]).fillMaxHeight(), fit.fontSize)
            }
        }
    }
    }
}

private class GlassLabelFit(val fontSize: TextUnit, val weights: List<Float>)

/**
 * Each tab as wide as its label needs, the labels as large as the bar allows: the width left over is
 * shared out in proportion. Where even the smallest size does not fit, the widths shrink together.
 */
private fun fitInWeightedSlots(
    labelWidths: List<Int>,
    measuredAtSize: Float,
    barPx: Float,
    minItemPx: Float,
    paddingPx: Float
): GlassLabelFit {
    fun needs(size: Float) = labelWidths.map { maxOf(minItemPx, it * size / measuredAtSize + paddingPx) }
    var size = minOf(measuredAtSize, GlassLabelMaxFontSize.value)
    while (size > LabelMinFontSize.value && needs(size).sum() > barPx) size -= LabelSizeStep
    return GlassLabelFit(size.sp, needs(size))
}

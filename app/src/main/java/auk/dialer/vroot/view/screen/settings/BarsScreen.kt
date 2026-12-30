package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSliderListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.screen.onboarding.RecentsPhonePreview
import auk.dialer.vroot.view.screen.onboarding.previewScreenWidth
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject

@Destination<RootGraph>
@Composable
fun BarsScreen(navigator: DestinationsNavigator) {
    val prefs = koinInject<PreferenceManager>()
    // Outside the scaffold, which starts anew as the glass effect is switched.
    val listState = rememberSettingsListState(SettingsPage.Bars)
    val settings by prefs.settingsChanged.collectAsState()
    val headerStyle = remember(settings) { prefs.topBarStyle() }
    val hideHeader = remember(settings) { prefs.hidesHeaderOnScroll() }
    val split = remember(settings) { prefs.floatingBottomNav() }
    val iconOnly = remember(settings) { prefs.getBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, false) }
    val sideMenu = remember(settings) { prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false) }
    val accent = remember(settings) { prefs.barAccent() }
    val glass = remember(settings) { prefs.hasGlassEffect() }
    val edgeToEdge = remember(settings) { prefs.getBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, false) }
    // Held here too: a tab being dragged moves on from its new place at once.
    var order by remember { mutableStateOf(prefs.getBottomNavOrder()) }
    var hidden by remember { mutableStateOf(prefs.getHiddenBottomNavTabs()) }
    val tabs = order.filterNot(hidden::contains)
    val width = previewScreenWidth()

    val attached = stringResource(R.string.settings_bar_style_attached)
    val headers = listOf(
        attached to PreferenceManager.TOP_BAR_ATTACHED,
        stringResource(R.string.settings_top_bar_style_floating) to PreferenceManager.TOP_BAR_FLOATING,
        stringResource(R.string.settings_top_bar_style_minimal) to PreferenceManager.TOP_BAR_MINIMAL
    )
    val bottomBars = listOf(attached to 0, stringResource(R.string.settings_bottom_nav_style_floating) to 1)

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.Bars),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_bars)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "preview", contentType = "preview") {
                AukExpressiveCard(title = stringResource(R.string.settings_bottom_nav_preview)) {
                    RecentsPhonePreview(prefs, sideMenu, tabs, width)
                    if (PreferenceManager.TAB_RECENTS !in tabs) {
                        Text(stringResource(R.string.settings_bars_sample), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item(key = "header", contentType = "options") {
                AukExpressiveCard(title = stringResource(R.string.settings_top_bar_title)) {
                    AukSelectListItem(
                        headline = stringResource(R.string.settings_top_bar_style),
                        supporting = headers.first { it.second == headerStyle }.first,
                        leadingIcon = Icons.Outlined.DashboardCustomize,
                        options = headers,
                        selectedValue = headerStyle,
                        onValueChange = { prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, it) }
                    )
                    AukDivider(Modifier.padding(horizontal = 16.dp))
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_interface_hide_header),
                        supporting = stringResource(R.string.settings_interface_hide_header_supporting),
                        leadingIcon = Icons.Outlined.VerticalAlignTop,
                        checked = hideHeader,
                        onCheckedChange = { prefs.setBoolean(PreferenceManager.KEY_HIDE_HEADER_ON_SCROLL, it) }
                    )
                }
            }
            item(key = "bottom", contentType = "options") {
                AukExpressiveCard(title = stringResource(R.string.onboarding_ready_bottom_bar)) {
                    AukSelectListItem(
                        headline = stringResource(R.string.settings_bottom_nav_style),
                        supporting = if (sideMenu) {
                            stringResource(R.string.settings_bottom_nav_style_side_menu)
                        } else {
                            bottomBars[if (split) 1 else 0].first
                        },
                        leadingIcon = Icons.Outlined.VerticalAlignBottom,
                        options = bottomBars,
                        selectedValue = if (split) 1 else 0,
                        enabled = !sideMenu,
                        onValueChange = { prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, it == 1) }
                    )
                    AukDivider(Modifier.padding(horizontal = 16.dp))
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_interface_icon_only_bar),
                        supporting = stringResource(R.string.settings_interface_icon_only_bar_supporting),
                        leadingIcon = Icons.Outlined.ViewStream,
                        checked = iconOnly,
                        enabled = !sideMenu,
                        onCheckedChange = { prefs.setBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, it) }
                    )
                }
            }
            item(key = "both", contentType = "options") {
                AukExpressiveCard(title = stringResource(R.string.settings_bars_both)) {
                    AukSliderListItem(
                        headline = stringResource(R.string.settings_interface_bar_accent),
                        supporting = stringResource(R.string.settings_interface_bar_accent_supporting),
                        leadingIcon = Icons.Outlined.FormatColorFill,
                        value = accent,
                        max = PreferenceManager.BAR_ACCENT_MAX,
                        valueLabel = if (accent == 0) stringResource(R.string.settings_interface_bar_accent_none) else accent.toString(),
                        onValueChange = { prefs.setInt(PreferenceManager.KEY_BAR_ACCENT, it) }
                    )
                    AukDivider(Modifier.padding(horizontal = 16.dp))
                    if (PreferenceManager.isGlassPossible) {
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_glass_effect),
                            supporting = stringResource(R.string.settings_interface_glass_effect_supporting),
                            leadingIcon = Icons.Outlined.BlurOn,
                            checked = glass,
                            onCheckedChange = prefs::setGlassEffect
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                    }
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_interface_edge_to_edge),
                        supporting = stringResource(R.string.settings_interface_edge_to_edge_supporting),
                        leadingIcon = Icons.Outlined.Fullscreen,
                        checked = edgeToEdge,
                        onCheckedChange = { prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, it) }
                    )
                }
            }
            if (PreferenceManager.isGlassPossible) item(key = "glass", contentType = "note") {
                Text(
                    stringResource(R.string.settings_bars_glass),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            item(key = "tabs", contentType = "tabs") {
                NavigationTabsCard(
                    title = stringResource(R.string.onboarding_navigation_tabs),
                    order = order,
                    hidden = hidden,
                    onChange = { newOrder, newHidden ->
                        order = newOrder
                        hidden = newHidden
                        prefs.setBottomNavOrder(newOrder)
                        prefs.setHiddenBottomNavTabs(newHidden)
                    }
                )
            }
            item(key = "reset", contentType = "reset") {
                OutlinedButton(
                    onClick = {
                        prefs.resetBottomNavLayout()
                        order = prefs.getBottomNavOrder()
                        hidden = prefs.getHiddenBottomNavTabs()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large
                ) {
                    Icon(Icons.Outlined.Restore, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_bottom_nav_reset))
                }
            }
        }
    }
}

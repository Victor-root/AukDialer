package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material.icons.outlined.VerticalAlignTop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.CallLogFilter
import auk.dialer.vroot.modal.data.displayLabel
import auk.dialer.vroot.view.components.AukAccentFilterBar
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukFilterChip
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSortChip
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.components.rememberGlassEnabled
import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.screen.onboarding.PhonePreview
import auk.dialer.vroot.view.screen.onboarding.RecentsPreview
import auk.dialer.vroot.view.screen.onboarding.previewScreenWidth
import auk.dialer.vroot.view.theme.LocalBarBandColor
import auk.dialer.vroot.view.theme.LocalEdgeToEdge
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject

@Destination<RootGraph>
@Composable
fun NavigationStylesScreen(navigator: DestinationsNavigator) {
    val prefs = koinInject<PreferenceManager>()
    val settings by prefs.settingsChanged.collectAsState()
    val style = remember(settings) { prefs.topBarStyle() }
    val floating = remember(settings) { prefs.floatingBottomNav() }
    val sideMenu = remember(settings) { prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false) }
    val tabs = remember(settings) { prefs.getVisibleBottomNavTabs() }
    val width = previewScreenWidth()
    var overflow by remember(floating, sideMenu, width) { mutableStateOf(false) }

    val attached = stringResource(R.string.settings_bar_style_attached)
    val headers = listOf(
        attached to PreferenceManager.TOP_BAR_ATTACHED,
        stringResource(R.string.settings_top_bar_style_floating) to PreferenceManager.TOP_BAR_FLOATING,
        stringResource(R.string.settings_top_bar_style_minimal) to PreferenceManager.TOP_BAR_MINIMAL
    )
    val split = stringResource(R.string.settings_bottom_nav_style_floating)
    val bars = listOf(attached to 0, split to 1)

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.NavigationStyles),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_navigation_styles)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = rememberSettingsListState(SettingsPage.NavigationStyles),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "preview", contentType = "preview") {
                AukExpressiveCard(title = stringResource(R.string.settings_bottom_nav_preview)) {
                    val glass = rememberGlassEnabled()
                    val edge = LocalEdgeToEdge.current
                    val colors = MaterialTheme.colorScheme
                    PhonePreview(
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        width = maxOf(190.dp, width * (190f / 412f)),
                        contentWidth = width,
                        systemBarsColor = if (glass && edge) colors.background else LocalBarBandColor.current,
                        navigationBarColor = when {
                            !edge -> LocalBarBandColor.current
                            glass || sideMenu || floating -> colors.background
                            else -> colors.surfaceContainer
                        }
                    ) {
                        RecentsPreview(
                            showBottomBar = !sideMenu,
                            topBarStyle = style,
                            floating = floating,
                            visibleTabs = tabs,
                            filters = { PreviewFilters() },
                            onOverflowChange = { overflow = it }
                        )
                    }
                    if (PreferenceManager.TAB_RECENTS !in tabs) {
                        Text(stringResource(R.string.settings_navigation_styles_sample), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item(key = "navigation", contentType = "navigation") {
                AukExpressiveCard(title = stringResource(R.string.settings_group_navigation)) {
                    AukSelectListItem(
                        headline = stringResource(R.string.settings_top_bar_style),
                        supporting = headers.first { it.second == style }.first,
                        leadingIcon = Icons.Outlined.VerticalAlignTop,
                        options = headers,
                        selectedValue = style,
                        onValueChange = { prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, it) }
                    )
                    AukDivider(Modifier.padding(horizontal = 16.dp))
                    AukSelectListItem(
                        headline = stringResource(R.string.onboarding_ready_bottom_bar),
                        supporting = when {
                            sideMenu -> stringResource(R.string.settings_bottom_nav_style_side_menu)
                            floating -> split
                            else -> attached
                        },
                        leadingIcon = Icons.Outlined.VerticalAlignBottom,
                        options = bars,
                        selectedValue = if (floating) 1 else 0,
                        enabled = !sideMenu,
                        onValueChange = { prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, it == 1) }
                    )
                    if (overflow) {
                        Text(
                            stringResource(R.string.settings_navigation_styles_overflow),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (PreferenceManager.isGlassPossible) item(key = "glass", contentType = "note") {
                Text(
                    stringResource(R.string.settings_navigation_styles_glass),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun PreviewFilters() {
    AukAccentFilterBar {
        item { AukSortChip(stringResource(R.string.call_sort_newest)) {} }
        items(CallLogFilter.entries) { filter ->
            AukFilterChip(
                label = filter.displayLabel(),
                selected = filter == CallLogFilter.All,
                onClick = {},
                isAllFilter = filter == CallLogFilter.All,
                onAccentBar = true
            )
        }
    }
}

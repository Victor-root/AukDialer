package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.components.AukSectionHeader
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun NavigationStylesScreen(
    navigator: DestinationsNavigator
) {
    val prefs = koinInject<PreferenceManager>()

    val visibleTabs = remember { prefs.getVisibleBottomNavTabs() }
    val defaultTab = prefs.getInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_RECENTS)
    val sideMenu = prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false)
    val iconOnly = prefs.getBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, false)
    var topStyle by remember { mutableIntStateOf(prefs.getTopBarStyle()) }
    var floating by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, false)) }
    val topOptions = listOf(
        stringResource(R.string.settings_bar_style_attached) to PreferenceManager.TOP_BAR_ATTACHED,
        stringResource(R.string.settings_top_bar_style_floating) to PreferenceManager.TOP_BAR_FLOATING,
        stringResource(R.string.settings_top_bar_style_minimal) to PreferenceManager.TOP_BAR_MINIMAL
    )
    val styleOptions = listOf(
        stringResource(R.string.settings_bar_style_attached) to 0,
        stringResource(R.string.settings_bottom_nav_style_floating) to 1
    )

    AukScaffold(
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
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom())
                .consumeWindowInsets(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(0.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                StyleSelector(
                    title = stringResource(R.string.settings_top_bar_style),
                    options = topOptions,
                    selected = topStyle,
                    onSelect = {
                        topStyle = it
                        prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, it)
                    }
                ) {
                    Box(Modifier.clearAndSetSemantics {}) {
                        TopBar(
                            navigator = navigator,
                            title = stringResource(R.string.nav_recents),
                            search = rememberHeaderSearchState(),
                            style = topStyle,
                            onMenuClick = if (sideMenu) ({}) else null,
                            filters = {},
                            actionsEnabled = false,
                            animate = false
                        )
                    }
                }
            }
            item {
                StyleSelector(
                    title = stringResource(R.string.settings_bottom_nav_style),
                    options = styleOptions,
                    selected = if (floating) 1 else 0,
                    enabled = !sideMenu,
                    onSelect = {
                        floating = it == 1
                        prefs.setBoolean(PreferenceManager.KEY_FLOATING_BOTTOM_NAV, floating)
                    }
                ) {
                    BottomNavigationPreview(visibleTabs, iconOnly, floating, defaultTab)
                }
                if (sideMenu) {
                    Text(
                        stringResource(R.string.settings_bottom_nav_style_side_menu),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleSelector(
    title: String,
    options: List<Pair<String, Int>>,
    selected: Int,
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
    preview: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    val previewHeight = maxOf(80.dp, 56.dp + labelHeight)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AukSectionHeader(title = title, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = previewHeight).background(colors.background),
            contentAlignment = Alignment.Center
        ) { preview() }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .height(IntrinsicSize.Min).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (label, value) ->
                val active = selected == value
                Box(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 84.dp)
                        .clip(shape)
                        .background(if (active) colors.secondaryContainer else colors.surface)
                        .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant, shape)
                        .selectable(active, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(value) })
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) colors.onSecondaryContainer else colors.onSurface,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

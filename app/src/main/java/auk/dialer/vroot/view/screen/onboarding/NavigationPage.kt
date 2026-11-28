package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.SwipeRight
import androidx.compose.material.icons.outlined.ViewStream
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukNavigationDrawer
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import org.koin.compose.koinInject

/** How to move between the tabs: the bottom bar or the side menu, and the tab the app opens on. */
@Composable
internal fun NavigationPage() {
    val prefs = koinInject<PreferenceManager>()
    var sideMenu by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false)) }
    var sideMenuSwipe by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, false)) }
    var iconOnly by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, false)) }
    var startTab by remember { mutableIntStateOf(prefs.getInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_RECENTS)) }
    val tabs = remember { prefs.getVisibleBottomNavTabs() }
    val tabOptions = listOf(
        stringResource(R.string.nav_recents) to PreferenceManager.TAB_RECENTS,
        stringResource(R.string.nav_favorites) to PreferenceManager.TAB_FAVORITES,
        stringResource(R.string.nav_contacts) to PreferenceManager.TAB_CONTACTS,
        stringResource(R.string.nav_voicemail) to PreferenceManager.TAB_VOICEMAIL,
        stringResource(R.string.nav_recordings) to PreferenceManager.TAB_RECORDINGS
    ).filter { (_, tab) -> tab in tabs }

    OnboardingPage(
        title = stringResource(R.string.onboarding_navigation_title),
        description = stringResource(R.string.onboarding_navigation_description),
        icon = Icons.Outlined.Explore
    ) {
        CenteredPreview {
            Box(modifier = Modifier.fillMaxSize()) {
                RecentsPreview(showBottomBar = !sideMenu)
                if (sideMenu) {
                    // The menu as it opens over the page, the page dimmed behind it.
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)))
                    AukNavigationDrawer(
                        tabs = tabs,
                        currentTab = PreferenceManager.TAB_RECENTS,
                        onTabSelected = {},
                        onOpen = {}
                    )
                }
            }
        }
        AukExpressiveCard {
            AukSwitchListItem(
                headline = stringResource(R.string.settings_interface_side_menu),
                supporting = stringResource(R.string.settings_interface_side_menu_supporting),
                leadingIcon = Icons.Outlined.Menu,
                checked = sideMenu,
                onCheckedChange = {
                    sideMenu = it
                    prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU, it)
                }
            )
            AukDivider(Modifier.padding(horizontal = 16.dp))
            if (sideMenu) {
                AukSwitchListItem(
                    headline = stringResource(R.string.settings_interface_side_menu_swipe),
                    supporting = stringResource(R.string.settings_interface_side_menu_swipe_supporting),
                    leadingIcon = Icons.Outlined.SwipeRight,
                    checked = sideMenuSwipe,
                    onCheckedChange = {
                        sideMenuSwipe = it
                        prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, it)
                    }
                )
            } else {
                AukSwitchListItem(
                    headline = stringResource(R.string.settings_interface_icon_only_bar),
                    supporting = stringResource(R.string.settings_interface_icon_only_bar_supporting),
                    leadingIcon = Icons.Outlined.ViewStream,
                    checked = iconOnly,
                    onCheckedChange = {
                        iconOnly = it
                        prefs.setBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, it)
                    }
                )
            }
            AukDivider(Modifier.padding(horizontal = 16.dp))
            AukSelectListItem(
                headline = stringResource(R.string.onboarding_navigation_start_tab),
                supporting = stringResource(R.string.settings_interface_default_bottom_bar_supporting),
                leadingIcon = Icons.Outlined.SpaceDashboard,
                options = tabOptions,
                selectedValue = startTab,
                onValueChange = {
                    startTab = it
                    prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, it)
                }
            )
        }
    }
}

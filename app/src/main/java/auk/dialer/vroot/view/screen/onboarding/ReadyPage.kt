package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.screen.settings.avatarShapeOptions
import auk.dialer.vroot.view.screen.settings.callBackgroundStyleLabel
import auk.dialer.vroot.view.theme.DEFAULT_PRIMARY_COLOR
import auk.dialer.vroot.view.theme.KEY_CUSTOM_PRIMARY_COLOR
import org.koin.compose.koinInject

/** What was chosen along the way, to look over before starting. */
@Composable
internal fun ReadyPage() {
    val prefs = koinInject<PreferenceManager>()
    // Read again on each change: the page is made ready before it is shown.
    val settingsVersion by prefs.settingsChanged.collectAsState()
    val dynamic = remember(settingsVersion) { prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, PreferenceManager.DEFAULT_DYNAMIC_COLORS) }
    val seed = remember(settingsVersion) { prefs.getInt(KEY_CUSTOM_PRIMARY_COLOR, DEFAULT_PRIMARY_COLOR) }
    val sideMenu = remember(settingsVersion) { prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false) }
    val background = remember(settingsVersion) { prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, PreferenceManager.CALL_BACKGROUND_ANIMATED) }
    val answerMode = remember(settingsVersion) { prefs.getInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, 0) }
    val avatarShape = remember(settingsVersion) { prefs.getInt(PreferenceManager.KEY_AVATAR_SHAPE, 0) }
    val colorNames = stringArrayResource(R.array.palette_color_names)
    val colorName = if (dynamic) {
        stringResource(R.string.settings_interface_material_you)
    } else {
        colorNames.getOrNull(LauncherIconManager.ICONS.indexOfFirst { it.color == seed }) ?: stringResource(R.string.settings_interface_material_you)
    }
    val answerName = answerModeOptions().firstOrNull { it.second == answerMode }?.first.orEmpty()

    PageCard {
        InfoRow(Icons.Outlined.Palette, stringResource(R.string.onboarding_colors_title), colorName)
        InfoRow(
            Icons.Outlined.Explore,
            stringResource(R.string.onboarding_navigation_title),
            stringResource(if (sideMenu) R.string.settings_interface_side_menu else R.string.onboarding_ready_bottom_bar)
        )
        InfoRow(
            Icons.Outlined.PhoneInTalk,
            stringResource(R.string.onboarding_call_title),
            "${callBackgroundStyleLabel(background)} · $answerName"
        )
        InfoRow(
            Icons.Outlined.AccountBox,
            stringResource(R.string.settings_group_avatars),
            avatarShapeOptions().firstOrNull { it.second == avatarShape }?.first.orEmpty()
        )
    }
}

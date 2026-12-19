package auk.dialer.vroot.view.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.LocalSettingsIconStyle
import auk.dialer.vroot.view.components.SettingsIconStyle
import auk.dialer.vroot.view.components.settingsIconShape
import org.koin.compose.koinInject

/** How the icon tiles of [page] look with the user's choices of colour and shape. */
@Composable
fun rememberSettingsIconStyle(page: SettingsPage, prefs: PreferenceManager = koinInject()): SettingsIconStyle {
    val settingsVersion by prefs.settingsChanged.collectAsState()
    val perSection = remember(settingsVersion) {
        prefs.getInt(PreferenceManager.KEY_SETTINGS_ICON_COLORS, PreferenceManager.SETTINGS_ICON_COLORS_THEME) ==
            PreferenceManager.SETTINGS_ICON_COLORS_SECTION
    }
    val shapeIndex = remember(settingsVersion) {
        prefs.getInt(PreferenceManager.KEY_SETTINGS_ICON_SHAPE, PreferenceManager.SETTINGS_ICON_SHAPE_ROUNDED)
    }
    val shape = settingsIconShape(shapeIndex)
    val seed = page.iconSeed.takeIf { perSection }
    return remember(seed, shapeIndex) { SettingsIconStyle(seed, shape) }
}

/** The rows in [content] take the icon colour of [page], on a screen whose own page is another. */
@Composable
fun SettingsPageIcons(page: SettingsPage, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSettingsIconStyle provides rememberSettingsIconStyle(page), content = content)
}

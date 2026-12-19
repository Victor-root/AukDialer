package auk.dialer.vroot.view.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import auk.dialer.vroot.view.theme.AUK_AVATAR_SHAPE_CIRCLE
import auk.dialer.vroot.view.theme.AUK_AVATAR_SHAPE_COOKIE
import auk.dialer.vroot.view.theme.LocalVividColors
import auk.dialer.vroot.view.theme.aukAvatarShape
import auk.dialer.vroot.view.theme.sectionTileColorFromSeed

/**
 * How the icon tiles of a settings page look: in the hue of [seed] when the page has one, the
 * theme's own otherwise, and in [shape] when it is not the rounded square.
 */
@Immutable
class SettingsIconStyle(val seed: Int?, val shape: Shape?)

/** Set once by the page, so that its rows need nothing of their own. Null outside the settings. */
val LocalSettingsIconStyle = staticCompositionLocalOf<SettingsIconStyle?> { null }

/** The tile shape of a [KEY_SETTINGS_ICON_SHAPE][auk.dialer.vroot.controller.util.PreferenceManager.KEY_SETTINGS_ICON_SHAPE] choice; null for the rounded square. */
@Composable
fun settingsIconShape(index: Int): Shape? = when (index) {
    AUK_AVATAR_SHAPE_CIRCLE, AUK_AVATAR_SHAPE_COOKIE -> aukAvatarShape(index)
    else -> null
}

/**
 * The container and content colours of a tile in the hue of [seed]: filled and strong with vivid
 * colours, as the theme's own tiles are, and a pale container with a coloured icon otherwise.
 */
@Composable
internal fun rememberSectionTileColors(seed: Int): Pair<Color, Color> {
    val vivid = LocalVividColors.current
    val tones = rememberTagTones(seed)
    return remember(seed, vivid, tones) {
        if (vivid) {
            sectionTileColorFromSeed(seed) to Color.White
        } else {
            tones.container to tones.onContainer
        }
    }
}

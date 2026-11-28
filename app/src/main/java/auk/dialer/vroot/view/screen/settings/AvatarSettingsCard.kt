package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import org.koin.compose.koinInject

/** How contacts' avatars look: their shape, their photo, their colours. In the settings and the setup alike. */
@Composable
fun AvatarSettingsCard() {
    val prefs = koinInject<PreferenceManager>()
    var colorfulAvatars by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_COLORFUL_AVATARS, true)) }
    var gradientAvatars by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_GRADIENT_AVATARS, false)) }
    var showPicture by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SHOW_PICTURE, true)) }
    var avatarShape by remember { mutableStateOf(prefs.getInt(PreferenceManager.KEY_AVATAR_SHAPE, 0)) }
    val avatarShapeOptions = avatarShapeOptions()
    AukExpressiveCard(title = stringResource(R.string.settings_group_avatars)) {
        AukSelectListItem(
            headline = stringResource(R.string.settings_interface_avatar_shape),
            supporting = stringResource(R.string.settings_interface_avatar_shape_supporting),
            leadingIcon = Icons.Outlined.AccountBox,
            options = avatarShapeOptions,
            selectedValue = avatarShape,
            onValueChange = { selected ->
                avatarShape = selected
                prefs.setInt(PreferenceManager.KEY_AVATAR_SHAPE, selected)
            },
            preview = { shape -> AvatarShapePreview(shape) }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        AukSwitchListItem(
            headline = stringResource(R.string.settings_interface_show_picture),
            supporting = stringResource(R.string.settings_interface_show_picture_supporting),
            leadingIcon = Icons.Outlined.AccountCircle,
            checked = showPicture,
            onCheckedChange = {
                showPicture = it
                prefs.setBoolean(PreferenceManager.KEY_SHOW_PICTURE, it)
            }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        AukSwitchListItem(
            headline = stringResource(R.string.settings_interface_colorful_avatars),
            supporting = stringResource(R.string.settings_interface_colorful_avatars_supporting),
            leadingIcon = Icons.Outlined.Palette,
            checked = colorfulAvatars,
            onCheckedChange = {
                colorfulAvatars = it
                prefs.setBoolean(PreferenceManager.KEY_COLORFUL_AVATARS, it)
            }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        AukSwitchListItem(
            headline = stringResource(R.string.settings_interface_gradient_avatars),
            supporting = stringResource(R.string.settings_interface_gradient_avatars_supporting),
            leadingIcon = Icons.Outlined.Gradient,
            checked = gradientAvatars,
            onCheckedChange = {
                gradientAvatars = it
                prefs.setBoolean(PreferenceManager.KEY_GRADIENT_AVATARS, it)
            }
        )
    }
}

/** The avatar shapes, each named, in the settings' order. */
@Composable
fun avatarShapeOptions(): List<Pair<String, Int>> = listOf(
    stringResource(R.string.settings_interface_avatar_shape_squircle) to 0,
    stringResource(R.string.settings_interface_avatar_shape_circle) to 1,
    stringResource(R.string.settings_interface_avatar_shape_square) to 2,
    stringResource(R.string.settings_interface_avatar_shape_cookie) to 3,
    stringResource(R.string.settings_interface_avatar_shape_clover) to 4,
    stringResource(R.string.settings_interface_avatar_shape_arch) to 5,
    stringResource(R.string.settings_interface_avatar_shape_pill) to 6,
    stringResource(R.string.settings_interface_avatar_shape_gem) to 7,
    stringResource(R.string.settings_interface_avatar_shape_sunny) to 8,
    stringResource(R.string.settings_interface_avatar_shape_heart) to 9,
    stringResource(R.string.settings_interface_avatar_shape_burst) to 10
)

package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FormatPaint
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukColorSwatch
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.theme.CUSTOM_PRIMARY_COLOR_UNSET
import auk.dialer.vroot.view.theme.KEY_CUSTOM_PRIMARY_COLOR
import auk.dialer.vroot.view.theme.accentColorFromSeed
import org.koin.compose.koinInject

/**
 * The app's colour, from the wallpaper or picked, and how strongly it is laid on. A picked colour
 * shows at once; the wallpaper's only once the app restarts, which finishing the setup does.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorsPage(dynamicAtStart: Boolean) {
    val prefs = koinInject<PreferenceManager>()
    var dynamic by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true)) }
    var customColor by remember { mutableIntStateOf(prefs.getInt(KEY_CUSTOM_PRIMARY_COLOR, CUSTOM_PRIMARY_COLOR_UNSET)) }
    var vivid by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_VIVID_COLORS, true)) }
    var amoled by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_AMOLED_MODE, false)) }
    // The launcher's twenty colours, each shown as the accent it gives, as in the settings.
    val palette = remember { LauncherIconManager.ICONS.map { (seed, _) -> seed to accentColorFromSeed(seed) } }
    val names = stringArrayResource(R.array.palette_color_names)

    OnboardingPage(
        title = stringResource(R.string.onboarding_colors_title),
        description = stringResource(R.string.onboarding_colors_description),
        icon = Icons.Outlined.Palette
    ) {
        CenteredPreview { RecentsPreview() }
        AukExpressiveCard(title = stringResource(R.string.settings_interface_primary_color), icon = Icons.Outlined.ColorLens) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AukColorSwatch(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    selected = dynamic,
                    icon = Icons.Outlined.Palette,
                    name = stringResource(R.string.settings_interface_material_you),
                    onClick = {
                        dynamic = true
                        prefs.setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true)
                    }
                )
                palette.forEachIndexed { index, (seed, swatch) ->
                    AukColorSwatch(
                        color = swatch,
                        selected = !dynamic && customColor == seed,
                        name = names.getOrNull(index),
                        onClick = {
                            dynamic = false
                            customColor = seed
                            prefs.setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false)
                            prefs.setInt(KEY_CUSTOM_PRIMARY_COLOR, seed)
                        }
                    )
                }
            }
            if (dynamic && !dynamicAtStart) {
                Text(
                    text = stringResource(R.string.onboarding_colors_wallpaper_later),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                )
            }
        }
        AukExpressiveCard {
            AukSwitchListItem(
                headline = stringResource(R.string.settings_interface_vivid_colors),
                supporting = stringResource(R.string.settings_interface_vivid_colors_supporting),
                leadingIcon = Icons.Outlined.FormatPaint,
                checked = vivid,
                onCheckedChange = {
                    vivid = it
                    prefs.setBoolean(PreferenceManager.KEY_VIVID_COLORS, it)
                }
            )
            AukDivider(Modifier.padding(horizontal = 16.dp))
            AukSwitchListItem(
                headline = stringResource(R.string.settings_interface_amoled),
                supporting = stringResource(R.string.settings_interface_amoled_supporting),
                leadingIcon = Icons.Outlined.DarkMode,
                checked = amoled,
                onCheckedChange = {
                    amoled = it
                    prefs.setBoolean(PreferenceManager.KEY_AMOLED_MODE, it)
                }
            )
        }
    }
}

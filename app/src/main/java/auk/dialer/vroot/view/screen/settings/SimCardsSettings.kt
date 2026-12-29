package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.modal.data.SimBadge
import auk.dialer.vroot.view.components.AukColorSwatch
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.view.components.AukDialogAction
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.components.AukSwatchGrid
import auk.dialer.vroot.view.components.DebugOnlyBadge
import auk.dialer.vroot.view.components.SimBadgeIcon
import auk.dialer.vroot.view.components.paletteColorName

/**
 * How the SIMs show on calls and in voicemail: with their name beside their badge or not, and
 * the name and colour each goes by, Android's own until the user gives it others.
 */
@Composable
fun SimCardsSettings(sims: List<SimBadge>, prefs: PreferenceManager, showName: Boolean) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    AukExpressiveCard {
        AukSwitchListItem(
            headline = stringResource(R.string.settings_sim_show_name),
            supporting = stringResource(R.string.settings_sim_show_name_supporting),
            leadingIcon = Icons.Outlined.Badge,
            checked = showName,
            onCheckedChange = { prefs.setBoolean(PreferenceManager.KEY_SIM_SHOW_NAME, it) }
        )
        sims.forEach { sim ->
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            AukListItem(
                headline = sim.name ?: stringResource(R.string.call_screen_sim_label, sim.number.toString()),
                supporting = stringResource(
                    if (SimBadges.isTestSim(sim)) R.string.settings_sim_test_rename_supporting else R.string.settings_sim_rename_supporting,
                    sim.number.toString()
                ),
                leadingContent = {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        SimBadgeIcon(sim, height = 26.dp)
                    }
                },
                onClick = { editing = sim.key },
                trailingContent = if (SimBadges.isTestSim(sim)) {
                    { DebugOnlyBadge() }
                } else {
                    null
                }
            )
        }
    }

    sims.firstOrNull { it.key == editing }?.let { sim ->
        SimDialog(
            sim = sim,
            currentName = prefs.getString(PreferenceManager.simNameKey(sim.key), null) ?: sim.systemName.orEmpty(),
            onDismissRequest = { editing = null },
            onSave = { name, color ->
                // The name Android gives it, or none, is no name of the app's own.
                val custom = name.trim().takeIf { it.isNotEmpty() && it != sim.systemName }
                prefs.setString(PreferenceManager.simNameKey(sim.key), custom)
                val colorKey = PreferenceManager.simColorKey(sim.key)
                if (color == null) prefs.remove(colorKey) else prefs.setInt(colorKey, color)
                editing = null
            }
        )
    }
}

/** Its name and colour, on a badge that shows them as they are picked. */
@Composable
private fun SimDialog(
    sim: SimBadge,
    currentName: String,
    onDismissRequest: () -> Unit,
    onSave: (String, Int?) -> Unit
) {
    var name by rememberSaveable(sim.key) { mutableStateOf(currentName) }
    // None for Android's own, so that it follows a change made there.
    var color by rememberSaveable(sim.key) { mutableStateOf(sim.color.takeIf { it != sim.systemColor }) }
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.call_screen_sim_label, sim.number.toString()),
        header = { SimBadgeIcon(sim.copy(color = color ?: sim.systemColor), height = 56.dp) },
        supportingText = sim.systemName
            ?.let { stringResource(R.string.settings_sim_rename_hint_android, it) }
            ?: stringResource(R.string.settings_sim_rename_hint_none),
        confirmAction = AukDialogAction(stringResource(R.string.action_save), { onSave(name, color) }),
        dismissAction = AukDialogAction(stringResource(R.string.action_cancel), onDismissRequest)
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.settings_sim_rename_label)) },
            placeholder = sim.systemName?.let { { Text(it) } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        Text(
            text = stringResource(R.string.number_tag_color),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AukSwatchGrid {
            AukColorSwatch(
                color = Color(sim.systemColor),
                selected = color == null,
                onClick = { color = null },
                icon = Icons.Outlined.SimCard,
                name = stringResource(R.string.settings_sim_color_android)
            )
            SimBadges.Colors.forEach { choice ->
                AukColorSwatch(
                    color = Color(choice),
                    selected = color == choice,
                    onClick = { color = choice },
                    name = paletteColorName(choice)
                )
            }
        }
    }
}

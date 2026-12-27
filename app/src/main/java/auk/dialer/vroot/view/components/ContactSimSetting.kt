package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SimCard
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
import org.koin.compose.koinInject

/** The row that chooses the SIM a contact is always called with. Nothing on a phone with a single SIM. */
@Composable
fun ContactSimSetting(contactId: String) {
    val accounts = rememberCallCapablePhoneAccounts()
    if (accounts.size < 2) return

    val prefs = koinInject<PreferenceManager>()
    val labels = rememberSimLabels(accounts)
    val details = rememberSimDetails(accounts)
    val defaultLabel = stringResource(R.string.settings_call_default_sim)
    val defaultDetail = labels.getOrNull(prefs.getInt("default_sim", 0) - 1) ?: stringResource(R.string.sim_ask_every_time)
    var chosenId by remember(contactId) { mutableStateOf(prefs.getContactSim(contactId)) }
    var showDialog by remember { mutableStateOf(false) }
    val chosen = accounts.find { it.id == chosenId }

    AukDivider(Modifier.padding(horizontal = 16.dp))
    AukListItem(
        headline = stringResource(R.string.contact_call_sim),
        supporting = if (chosen == null) defaultLabel else labels[accounts.indexOf(chosen)],
        leadingIcon = Icons.Outlined.SimCard,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        AukSelectionDialog(
            onDismissRequest = { showDialog = false },
            title = stringResource(R.string.contact_call_sim),
            items = listOf(null) + accounts,
            itemLabel = { if (it == null) defaultLabel else labels[accounts.indexOf(it)] },
            itemSupporting = { if (it == null) defaultDetail else details[accounts.indexOf(it)] },
            icon = Icons.Outlined.SimCard,
            itemIcon = { Icons.Outlined.SimCard },
            isSelected = { it == chosen },
            onItemSelected = {
                prefs.setContactSim(contactId, it?.id)
                chosenId = it?.id
                showDialog = false
            }
        )
    }
}

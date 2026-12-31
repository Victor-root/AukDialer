package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PhoneCallback
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Voicemail
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.modal.data.IncomingRule
import org.koin.compose.viewmodel.koinActivityViewModel

/** The row that chooses what becomes of a contact's calls. */
@Composable
fun ContactIncomingSetting(contactId: String) {
    val contacts: ContactsViewModel = koinActivityViewModel()
    var rule by remember(contactId) { mutableStateOf(IncomingRule.Ring) }
    var showDialog by remember { mutableStateOf(false) }
    LaunchedEffect(contactId) { rule = contacts.getIncomingRule(contactId) }

    val labels = mapOf(
        IncomingRule.Ring to stringResource(R.string.contact_incoming_ring),
        IncomingRule.Voicemail to stringResource(R.string.contact_incoming_voicemail),
        IncomingRule.HangUp to stringResource(R.string.contact_incoming_hang_up)
    )
    val details = mapOf(
        IncomingRule.Ring to "",
        IncomingRule.Voicemail to stringResource(R.string.contact_incoming_voicemail_supporting),
        IncomingRule.HangUp to stringResource(R.string.contact_incoming_hang_up_supporting)
    )

    AukDivider(Modifier.padding(horizontal = 16.dp))
    AukListItem(
        headline = stringResource(R.string.contact_incoming),
        supporting = labels.getValue(rule),
        leadingIcon = Icons.AutoMirrored.Outlined.PhoneCallback,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        AukSelectionDialog(
            onDismissRequest = { showDialog = false },
            title = stringResource(R.string.contact_incoming),
            items = IncomingRule.entries,
            itemLabel = labels::getValue,
            itemSupporting = details::getValue,
            icon = Icons.AutoMirrored.Outlined.PhoneCallback,
            itemIcon = {
                when (it) {
                    IncomingRule.Ring -> Icons.Outlined.NotificationsActive
                    IncomingRule.Voicemail -> Icons.Outlined.Voicemail
                    IncomingRule.HangUp -> Icons.Outlined.CallEnd
                }
            },
            isSelected = { it == rule },
            onItemSelected = {
                rule = it
                contacts.setIncomingRule(contactId, it)
            }
        )
    }
}

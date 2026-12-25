package auk.dialer.vroot.view.screen.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import android.accounts.Account
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSelectionDialog
import auk.dialer.vroot.view.components.ContactStorageOption
import auk.dialer.vroot.view.components.rememberContactStorageOptions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

// Not a place of its own: no choice made.
private const val LAST_USED = ""

/** Where a new contact is saved unless another place is picked while creating it. */
@Composable
fun NewContactStorageSetting() {
    val viewModel: ContactsViewModel = koinActivityViewModel()
    val prefs = koinInject<PreferenceManager>()
    val accounts by viewModel.writableAccounts.collectAsState()
    val cloudDefaultAccount by produceState<Account?>(null) { value = viewModel.getCloudDefaultAccount() }
    var storage by remember { mutableStateOf(prefs.getString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, null) ?: LAST_USED) }
    var showPicker by rememberSaveable { mutableStateOf(false) }

    // An account added to the phone since the list was read is offered too.
    LaunchedEffect(Unit) { viewModel.fetchAccounts() }

    val lastUsed = ContactStorageOption(
        key = LAST_USED,
        label = stringResource(R.string.settings_new_contact_storage_last_used),
        supporting = stringResource(R.string.settings_new_contact_storage_last_used_supporting),
        icon = Icons.Outlined.History
    )
    val options = listOf(lastUsed) + rememberContactStorageOptions(accounts, cloudDefaultAccount)
    // An account gone from the phone leaves new contacts on the last one used.
    val current = options.firstOrNull { it.key == storage } ?: lastUsed

    AukListItem(
        headline = stringResource(R.string.settings_new_contact_storage),
        supporting = current.label,
        leadingIcon = Icons.Outlined.PersonAdd,
        onClick = { showPicker = true }
    )

    if (showPicker) {
        AukSelectionDialog(
            onDismissRequest = { showPicker = false },
            title = stringResource(R.string.settings_new_contact_storage_choose),
            icon = Icons.Outlined.PersonAdd,
            items = options,
            itemLabel = { it.label },
            itemSupporting = { it.supporting },
            itemIcon = { it.icon },
            isEnabled = { it.enabled },
            isSelected = { it.key == current.key },
            onItemSelected = {
                storage = it.key
                prefs.setString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, it.key.ifEmpty { null })
            }
        )
    }
}

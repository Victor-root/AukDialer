package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.view.components.LocalPrivacyMask
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.matchesSearch
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.view.components.*
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun SpeedDialScreen(
    navigator: DestinationsNavigator
) {
    val prefs = koinInject<PreferenceManager>()
    val contactsVM: ContactsViewModel = koinActivityViewModel()
    val allContacts by contactsVM.allContacts.collectAsState()
    val settingsState by prefs.settingsChanged.collectAsState()

    var speedDialEnabled by remember(settingsState) { 
        mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SPEED_DIAL, true)) 
    }
    
    var showContactPicker by remember { mutableStateOf<Int?>(null) }

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.SpeedDial),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_speed_dial_title)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                AukExpressiveCard {
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_speed_dial_enable),
                        supporting = stringResource(R.string.settings_speed_dial_enable_supporting),
                        leadingIcon = Icons.Outlined.Speed,
                        checked = speedDialEnabled,
                        onCheckedChange = {
                            speedDialEnabled = it
                            prefs.setBoolean(PreferenceManager.KEY_SPEED_DIAL, it)
                        }
                    )
                }
            }

            item {
                AukSectionHeader(title = stringResource(R.string.settings_speed_dial_assignments_header))
            }

            items(8) { index ->
                val key = index + 2
                val mapping = prefs.getString("speed_dial_$key", null)
                // "name|number", split on the last "|": a name may contain one.
                val name = mapping?.takeIf { "|" in it }?.substringBeforeLast("|")
                val number = mapping?.takeIf { "|" in it }?.substringAfterLast("|")

                AukExpressiveCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = key.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.width(16.dp))
                        
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name?.let { LocalPrivacyMask.current.name(it) } ?: stringResource(R.string.settings_speed_dial_not_assigned),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (name == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                            if (number != null) {
                                Text(
                                    text = LocalPrivacyMask.current.number(number),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (mapping != null) {
                            IconButton(onClick = {
                                prefs.setString("speed_dial_$key", null)
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_clear), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        
                        IconButton(onClick = { showContactPicker = key }) {
                            Icon(if (mapping == null) Icons.Default.Add else Icons.Default.Add, contentDescription = stringResource(R.string.content_desc_assign))
                        }
                    }
                }
            }
        }
    }

    if (showContactPicker != null) {
        ContactPickerDialog(
            contacts = allContacts,
            onDismissRequest = { showContactPicker = null },
            onContactSelected = { contact ->
                val number = contact.phoneNumbers.firstOrNull()
                if (number != null) {
                    prefs.setString("speed_dial_${showContactPicker!!}", "${contact.name}|$number")
                }
                showContactPicker = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactPickerDialog(
    contacts: List<Contact>,
    onDismissRequest: () -> Unit,
    onContactSelected: (Contact) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredContacts = remember(searchQuery, contacts) {
        if (searchQuery.isEmpty()) contacts
        else contacts.filter { it.matchesSearch(searchQuery) }
    }

    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.settings_speed_dial_search_contact),
        icon = Icons.Outlined.PersonSearch,
        dismissAction = auk.dialer.vroot.view.components.AukDialogAction(
            label = stringResource(R.string.action_cancel),
            onClick = onDismissRequest
        )
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.search_contacts_placeholder)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (filteredContacts.isEmpty()) {
            Text(
                text = stringResource(R.string.search_no_results_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val privacy = LocalPrivacyMask.current
                filteredContacts.take(30).forEach { contact ->
                    AukListItem(
                        headline = privacy.name(contact.name),
                        supporting = contact.phoneNumbers.firstOrNull()?.let { privacy.number(it) } ?: stringResource(R.string.settings_speed_dial_no_number),
                        headlineMaxLines = 2,
                        supportingMaxLines = 2,
                        avatarName = contact.name,
                        photoUri = contact.photoUri,
                        onClick = {
                            onContactSelected(contact)
                            onDismissRequest()
                        }
                    )
                }
            }
        }
    }
}

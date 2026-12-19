package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.view.theme.callButtonColors
import auk.dialer.vroot.view.components.LocalPrivacyMask
import auk.dialer.vroot.view.components.rememberContactPageOpener
import auk.dialer.vroot.view.components.AukScaffold
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.matchesSearch
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.makeCall
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.view.components.AukAvatar
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.view.components.ConfirmDeleteContactsDialog
import auk.dialer.vroot.view.components.AukSelectionDialog
import auk.dialer.vroot.view.components.AukDropdownMenu
import auk.dialer.vroot.view.components.AukDropdownMenuItem
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukLoadingIndicatorView
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.ContactEditScreenDestination
import com.ramcosta.composedestinations.generated.destinations.ContactSelectionScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import com.ramcosta.composedestinations.result.NavResult
import com.ramcosta.composedestinations.result.ResultRecipient
import org.koin.compose.viewmodel.koinActivityViewModel
import auk.dialer.vroot.view.theme.aukOnTint
import auk.dialer.vroot.view.theme.aukTint
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun PrivateContactsScreen(
    navigator: DestinationsNavigator,
    resultRecipient: ResultRecipient<ContactSelectionScreenDestination, String>
) {
    val context = LocalContext.current
    val viewModel: ContactsViewModel = koinActivityViewModel()
    val contactPage = rememberContactPageOpener(navigator)
    val allContacts by viewModel.allContacts.collectAsState()
    val privateContacts = remember(allContacts) { allContacts.filter { it.isPrivate } }
    val availableAccounts by viewModel.availableAccounts.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedContactIds by remember { mutableStateOf(setOf<String>()) }
    var pendingDeletion by remember { mutableStateOf<List<String>>(emptyList()) }
    if (pendingDeletion.isNotEmpty()) {
        ConfirmDeleteContactsDialog(
            count = pendingDeletion.size,
            onDismissRequest = { pendingDeletion = emptyList() },
            onConfirm = {
                viewModel.deleteContacts(pendingDeletion)
                selectedContactIds = selectedContactIds - pendingDeletion.toSet()
            }
        )
    }
    var showMoveAccountDialog by remember { mutableStateOf(false) }
    var targetContactsToMove by remember { mutableStateOf<List<Contact>>(emptyList()) }

    val isSelecting = selectedContactIds.isNotEmpty()

    // Read here rather than inside the onClick lambdas below: stringResource is a composable
    // function, and onClick runs outside composition.
    val selectContactsTitle = stringResource(R.string.private_contacts_select_title)
    val makePrivateAction = stringResource(R.string.private_contacts_make_private_action)

    resultRecipient.onNavResult { result ->
        when (result) {
            is NavResult.Value -> {
                val csvValue = result.value
                csvValue.split(",").forEach { item ->
                    val trimmed = item.trim()
                    if (trimmed.isNotBlank()) {
                        val targetContact = allContacts.find { c ->
                            c.id == trimmed || c.phoneNumbers.any { num -> num == trimmed }
                        }
                        if (targetContact != null) {
                            viewModel.makeContactPrivate(targetContact.id)
                        }
                    }
                }
            }
            else -> {}
        }
    }

    val filteredPrivateContacts = remember(privateContacts, searchQuery) {
        if (searchQuery.isBlank()) {
            privateContacts
        } else {
            privateContacts.filter { it.matchesSearch(searchQuery) }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/vcard"),
        onResult = { uri ->
            uri?.let { viewModel.exportPrivateContacts(it) }
        }
    )

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri ->
            uri?.let { viewModel.importPrivateContacts(it) }
        }
    )

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.PrivateContacts),
        topBar = {
            if (isSelecting) {
                TopAppBar(
                    title = {
                        AukTopBarTitle(
                            text = pluralStringResource(R.plurals.selection_count_selected, selectedContactIds.size, selectedContactIds.size),
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { selectedContactIds = emptySet() }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { pendingDeletion = selectedContactIds.toList() }
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
                        }
                        IconButton(
                            onClick = {
                                val targets = privateContacts.filter { selectedContactIds.contains(it.id) }
                                targetContactsToMove = targets
                                showMoveAccountDialog = true
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = stringResource(R.string.contact_move_to_public_storage))
                        }
                        IconButton(
                            onClick = {
                                selectedContactIds.forEach { viewModel.makeContactPublic(it) }
                                selectedContactIds = emptySet()
                            }
                        ) {
                            Icon(Icons.Outlined.LockOpen, contentDescription = stringResource(R.string.contact_move_to_public_storage))
                        }
                    },
                    colors = aukAccentTopAppBarColors()
                )
            } else {
                TopAppBar(
                    colors = aukAccentTopAppBarColors(),
                    title = { AukTopBarTitle(stringResource(R.string.settings_private_title)) },
                    navigationIcon = {
                        IconButton(onClick = { navigator.navigateUp() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    }
                )
            }
        }
    ) { padding ->
        if (isLoading) {
            AukLoadingIndicatorView(modifier = Modifier.fillMaxSize())
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding.aukExceptBottom()),
                contentPadding = aukScrollContentPadding(16.dp, padding),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    modifier = Modifier.size(48.dp),
                                    shape = CircleShape,
                                    color = aukTint(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                    contentColor = aukOnTint(MaterialTheme.colorScheme.primary)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(24.dp))
                                    }
                                }
                                Spacer(Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.settings_private_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = pluralStringResource(R.plurals.private_contacts_count, privateContacts.size, privateContacts.size) + " • " + stringResource(R.string.settings_private_manage_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = {
                                        navigator.navigate(
                                            ContactSelectionScreenDestination(
                                                title = selectContactsTitle,
                                                isMultiSelect = true,
                                                actionButtonText = makePrivateAction,
                                                returnContactId = true
                                            )
                                        )
                                    },
                                    modifier = Modifier.weight(1.2f),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Icon(Icons.Outlined.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.private_contacts_pick_short_button), style = MaterialTheme.typography.labelMedium)
                                }
                                FilledTonalButton(
                                    onClick = { importLauncher.launch("text/vcard") },
                                    modifier = Modifier.weight(0.9f),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_import), style = MaterialTheme.typography.labelMedium)
                                }
                                FilledTonalButton(
                                    onClick = { exportLauncher.launch("private_contacts.vcf") },
                                    modifier = Modifier.weight(0.9f),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_export), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                if (privateContacts.isNotEmpty()) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.search_contacts_placeholder)) },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = null)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }

                if (filteredPrivateContacts.isEmpty()) {
                    item {
                        AukExpressiveCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    modifier = Modifier.size(64.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) stringResource(R.string.search_no_results_title) else stringResource(R.string.settings_private_empty),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.settings_manage_private_contacts_supporting),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(20.dp))
                                Button(
                                    onClick = {
                                        navigator.navigate(
                                            ContactSelectionScreenDestination(
                                                title = selectContactsTitle,
                                                isMultiSelect = true,
                                                actionButtonText = makePrivateAction,
                                                returnContactId = true
                                            )
                                        )
                                    },
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Icon(Icons.Outlined.PersonSearch, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.private_contacts_pick_button))
                                }
                            }
                        }
                    }
                } else {
                    items(filteredPrivateContacts, key = { "private_${it.id}_${it.name.hashCode()}" }) { contact ->
                        val isSelected = selectedContactIds.contains(contact.id)
                        PrivateContactCard(
                            contact = contact,
                            isSelected = isSelected,
                            isSelecting = isSelecting,
                            onSelect = {
                                selectedContactIds = if (isSelected) {
                                    selectedContactIds - contact.id
                                } else {
                                    selectedContactIds + contact.id
                                }
                            },
                            onClick = {
                                if (isSelecting) {
                                    selectedContactIds = if (isSelected) {
                                        selectedContactIds - contact.id
                                    } else {
                                        selectedContactIds + contact.id
                                    }
                                } else {
                                    contactPage.open(contact.id)
                                }
                            },
                            onCall = {
                                contact.phoneNumbers.firstOrNull()?.let { num -> makeCall(context, num) }
                            },
                            onMoveToPublic = { viewModel.makeContactPublic(contact.id) },
                            onMoveToAccount = {
                                targetContactsToMove = listOf(contact)
                                showMoveAccountDialog = true
                            },
                            onEdit = { navigator.navigate(ContactEditScreenDestination(contactId = contact.id)) },
                            onDelete = { pendingDeletion = listOf(contact.id) }
                        )
                    }
                }

                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }

    if (showMoveAccountDialog && targetContactsToMove.isNotEmpty()) {
        val publicLabel = stringResource(R.string.contact_move_to_public_storage)
        val publicDesc = stringResource(R.string.contact_visible_to_other_apps)
        val privacy = LocalPrivacyMask.current
        val storageOptions = remember(availableAccounts, publicLabel, privacy) {
            listOf("public" to Pair(publicLabel, publicDesc)) +
            availableAccounts.map { acc -> acc.name to Pair(privacy.text(acc.name), acc.type) }
        }
        AukSelectionDialog(
            onDismissRequest = {
                showMoveAccountDialog = false
                targetContactsToMove = emptyList()
            },
            title = publicLabel,
            icon = Icons.AutoMirrored.Outlined.DriveFileMove,
            items = storageOptions,
            itemLabel = { option -> option.second.first },
            itemSupporting = { option -> option.second.second },
            itemIcon = { option -> if (option.first == "public") Icons.Outlined.PhoneAndroid else Icons.Outlined.Cloud },
            onItemSelected = { selected ->
                val ids = targetContactsToMove.map { contact -> contact.id }
                if (selected.first == "public") {
                    ids.forEach { id -> viewModel.makeContactPublic(id) }
                } else {
                    val targetAcc = availableAccounts.find { acc -> acc.name == selected.first }
                    if (targetAcc != null) {
                        viewModel.moveContacts(ids, targetAcc)
                    }
                }
                if (isSelecting) selectedContactIds = emptySet()
                showMoveAccountDialog = false
                targetContactsToMove = emptyList()
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PrivateContactCard(
    contact: Contact,
    isSelected: Boolean,
    isSelecting: Boolean,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    onCall: () -> Unit,
    onMoveToPublic: () -> Unit,
    onMoveToAccount: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val cardContainerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    AukExpressiveCard(
        modifier = Modifier.clip(MaterialTheme.shapes.large),
        containerColor = cardContainerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onSelect
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelecting) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onSelect() },
                    modifier = Modifier.padding(end = 8.dp)
                )
            }

            AukAvatar(
                name = contact.name,
                photoUri = contact.photoUri,
                modifier = Modifier.size(48.dp)
            )

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = LocalPrivacyMask.current.name(contact.name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        contentColor = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(10.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = stringResource(R.string.contact_filter_private),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                if (contact.phoneNumbers.isNotEmpty()) {
                    Text(
                        text = LocalPrivacyMask.current.number(contact.phoneNumbers.first()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (contact.phoneNumbers.isNotEmpty() && !isSelecting) {
                IconButton(onClick = onCall) {
                    Icon(
                        Icons.Outlined.Call,
                        contentDescription = stringResource(R.string.content_desc_call_named, contact.name),
                        tint = MaterialTheme.callButtonColors.icon
                    )
                }
            }

            var showMenu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = null)
                }
                AukDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    AukDropdownMenuItem(
                        text = { Text(stringResource(R.string.action_edit)) },
                        onClick = {
                            showMenu = false
                            onEdit()
                        },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) }
                    )
                    AukDropdownMenuItem(
                        text = { Text(stringResource(R.string.contact_move_to_public_storage)) },
                        onClick = {
                            showMenu = false
                            onMoveToPublic()
                        },
                        leadingIcon = { Icon(Icons.Outlined.LockOpen, contentDescription = null) }
                    )
                    AukDropdownMenuItem(
                        text = { Text(stringResource(R.string.contact_move_to_account)) },
                        onClick = {
                            showMenu = false
                            onMoveToAccount()
                        },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) }
                    )
                    AukDropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete)) },
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        destructive = true
                    )
                }
            }
        }
    }
}

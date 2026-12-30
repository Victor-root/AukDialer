package auk.dialer.vroot.view.screen.settings

import android.accounts.Account
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallLogViewModel
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.ContactUtils
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.makeCall
import auk.dialer.vroot.controller.util.matchesSearch
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.repository.CallLogRepository
import auk.dialer.vroot.view.components.AukDropdownMenu
import auk.dialer.vroot.view.components.AukDropdownMenuItem
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukExpressiveCardSegment
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukLoadingIndicatorView
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSelectionActionBar
import auk.dialer.vroot.view.components.AukSelectionDialog
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.components.ConfirmDeleteContactsDialog
import auk.dialer.vroot.view.components.LocalPrivacyMask
import auk.dialer.vroot.view.components.PrivateContactsLock
import auk.dialer.vroot.view.components.rememberContactPageOpener
import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukOnTint
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import auk.dialer.vroot.view.theme.aukTint
import auk.dialer.vroot.view.theme.callButtonColors
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.ContactEditScreenDestination
import com.ramcosta.composedestinations.generated.destinations.ContactSelectionScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import com.ramcosta.composedestinations.result.NavResult
import com.ramcosta.composedestinations.result.ResultRecipient
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun PrivateContactsScreen(
    navigator: DestinationsNavigator,
    resultRecipient: ResultRecipient<ContactSelectionScreenDestination, String>
) {
    val context = LocalContext.current
    val viewModel: ContactsViewModel = koinActivityViewModel()
    val callLogViewModel: CallLogViewModel = koinActivityViewModel()
    val prefs = koinInject<PreferenceManager>()
    val contactPage = rememberContactPageOpener(navigator)
    val allContacts by viewModel.allContacts.collectAsState()
    val privateContacts by viewModel.privateContacts.collectAsState()
    val writableAccounts by viewModel.writableAccounts.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    // Hidden contacts are kept behind the phone's own lock.
    val isLocked = privateContacts.any { it.isHidden } && !PrivateContactsLock.isUnlocked &&
        PrivateContactsLock.isAvailable(context)
    LaunchedEffect(isLocked) {
        if (isLocked) PrivateContactsLock.unlock(context)
    }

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
    val scope = rememberCoroutineScope()
    var pendingMove by remember { mutableStateOf<PendingMove?>(null) }
    val askWhereToMove = { contacts: List<Contact> ->
        scope.launch {
            val ids = contacts.map { it.id }
            pendingMove = PendingMove(ids, viewModel.getHomeAccount(ids), viewModel.getCloudDefaultAccount())
        }
        Unit
    }
    LaunchedEffect(Unit) { viewModel.fetchAccounts() }

    val isSelecting = selectedContactIds.isNotEmpty()
    BackHandler(enabled = isSelecting) { selectedContactIds = emptySet() }
    // A contact deleted or moved out leaves the selection.
    LaunchedEffect(privateContacts) {
        val present = privateContacts.map { it.id }.toSet()
        selectedContactIds = selectedContactIds.filter { it in present }.toSet()
    }

    // Read here rather than inside the onClick lambdas below: stringResource is a composable
    // function, and onClick runs outside composition.
    val selectContactsTitle = stringResource(R.string.private_contacts_select_title)
    val makePrivateAction = stringResource(R.string.private_contacts_make_private_action)
    val pickContacts = {
        navigator.navigate(
            ContactSelectionScreenDestination(
                title = selectContactsTitle,
                actionButtonText = makePrivateAction,
                returnContactId = true
            )
        )
    }

    resultRecipient.onNavResult { result ->
        if (result is NavResult.Value) {
            result.value.lines().filter { it.isNotBlank() }.forEach(viewModel::makeContactPrivate)
        }
    }

    val filteredPrivateContacts = remember(privateContacts, searchQuery) {
        if (searchQuery.isBlank()) privateContacts else privateContacts.filter { it.matchesSearch(searchQuery) }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/vcard")) { uri ->
        uri?.let { viewModel.exportPrivateContacts(it) }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importPrivateContacts(it) }
    }

    val selectedContacts = privateContacts.filter { it.id in selectedContactIds }
    // Hides the selection, unless all of it is hidden already: it is then shown again.
    val selectionHidden = selectedContacts.isNotEmpty() && selectedContacts.all { it.isHidden }

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.PrivateContacts),
        headerHeld = isSelecting,
        topBar = {
            if (isSelecting) {
                AukSelectionActionBar(selectedContactIds.size, onClearSelection = { selectedContactIds = emptySet() }) {
                    val allSelected = filteredPrivateContacts.all { it.id in selectedContactIds }
                    IconButton(
                        onClick = { selectedContactIds = filteredPrivateContacts.map { it.id }.toSet() },
                        enabled = !allSelected
                    ) {
                        Icon(Icons.Outlined.SelectAll, stringResource(R.string.action_select_all))
                    }
                    IconButton(onClick = {
                        viewModel.setContactsHidden(selectedContactIds.toList(), !selectionHidden)
                        selectedContactIds = emptySet()
                    }) {
                        if (selectionHidden) {
                            Icon(Icons.Outlined.Visibility, stringResource(R.string.action_unhide))
                        } else {
                            Icon(Icons.Outlined.VisibilityOff, stringResource(R.string.action_hide))
                        }
                    }
                    IconButton(onClick = { askWhereToMove(selectedContacts) }) {
                        Icon(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.contact_move_to_public_storage))
                    }
                    IconButton(onClick = { pendingDeletion = selectedContactIds.toList() }) {
                        Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete_permanently))
                    }
                }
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
        when {
            isLoading -> AukLoadingIndicatorView(modifier = Modifier.fillMaxSize())
            isLocked -> PrivateContactsLocked(
                onUnlock = { PrivateContactsLock.unlock(context) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
            )
            else -> LazyColumn(
                state = rememberSettingsListState(SettingsPage.PrivateContacts),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding.aukExceptBottom()),
                contentPadding = aukScrollContentPadding(16.dp, padding)
            ) {
                item(key = "header") {
                    PrivateContactsHeader(
                        count = privateContacts.size,
                        onPick = pickContacts,
                        onImport = { importLauncher.launch(VCARD_TYPES) },
                        onExport = { exportLauncher.launch("private_contacts.vcf") },
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }

                item(key = "hidden") {
                    HiddenContactsCard(
                        callsKeptOut = prefs.getInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, 0),
                        onCallsKeptOutChange = {
                            prefs.setInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, it)
                            callLogViewModel.fetchLogs()
                        },
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }

                if (privateContacts.isNotEmpty()) {
                    item(key = "search") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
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
                    item(key = "empty") {
                        PrivateContactsEmpty(isSearching = searchQuery.isNotBlank(), onPick = pickContacts)
                    }
                } else {
                    itemsIndexed(filteredPrivateContacts, key = { _, contact -> contact.id }, contentType = { _, _ -> "contact" }) { index, contact ->
                        val isSelected = contact.id in selectedContactIds
                        val toggleSelection = {
                            selectedContactIds = if (isSelected) selectedContactIds - contact.id else selectedContactIds + contact.id
                        }
                        AukExpressiveCardSegment(
                            isFirst = index == 0,
                            isLast = index == filteredPrivateContacts.lastIndex,
                            isCompact = true,
                            selected = isSelected
                        ) {
                            PrivateContactRow(
                                contact = contact,
                                isSelected = isSelected,
                                isSelecting = isSelecting,
                                onClick = { if (isSelecting) toggleSelection() else contactPage.open(contact.id) },
                                onLongClick = toggleSelection,
                                onCall = { contact.phoneNumbers.firstOrNull()?.let { num -> makeCall(context, num, contactId = contact.id) } },
                                onToggleHidden = { viewModel.setContactsHidden(listOf(contact.id), !contact.isHidden) },
                                onMove = { askWhereToMove(listOf(contact)) },
                                onEdit = { navigator.navigate(ContactEditScreenDestination(contactId = contact.id)) },
                                onDelete = { pendingDeletion = listOf(contact.id) }
                            )
                        }
                    }
                }

                item(key = "end") { Spacer(Modifier.height(80.dp)) }
            }
        }
    }

    pendingMove?.let { move ->
        val privacy = LocalPrivacyMask.current
        val resources = LocalResources.current
        AukSelectionDialog(
            onDismissRequest = { pendingMove = null },
            title = stringResource(R.string.contact_move_to_public_storage),
            icon = Icons.AutoMirrored.Outlined.DriveFileMove,
            // Null is the phone's own memory.
            items = listOf<Account?>(null) + writableAccounts,
            itemLabel = { account ->
                if (account == null) resources.getString(R.string.label_local_memory)
                else ContactUtils.getAccountTitle(context, account, privacy)
            },
            itemSupporting = { account ->
                when {
                    account != null -> ContactUtils.getAccountSubtitle(context, account, privacy).orEmpty()
                    move.cloudDefault != null -> resources.getString(R.string.contact_edit_local_memory_unavailable)
                    else -> resources.getString(R.string.contact_move_local_memory_supporting)
                }
            },
            itemIcon = { account -> account?.let(ContactUtils::getAccountIcon) ?: Icons.Outlined.PhoneAndroid },
            isEnabled = { account -> account != null || move.cloudDefault == null },
            isSelected = { account -> account != null && account == move.home },
            onItemSelected = { account ->
                viewModel.moveContacts(move.contactIds, account)
                selectedContactIds = emptySet()
            }
        )
    }
}

/** Private contacts about to leave: the account they came from is shown as the one to pick. */
private class PendingMove(val contactIds: List<String>, val home: Account?, val cloudDefault: Account?)

@Composable
private fun PrivateContactsHeader(
    count: Int,
    onPick: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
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
                        text = pluralStringResource(R.plurals.private_contacts_count, count, count) + " • " + stringResource(R.string.settings_private_manage_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            HeaderButtons {
                Button(
                    onClick = onPick,
                    contentPadding = HeaderButtonPadding,
                    shape = MaterialTheme.shapes.medium
                ) {
                    HeaderButtonContent(Icons.Outlined.PersonSearch, R.string.private_contacts_pick_short_button)
                }
                FilledTonalButton(
                    onClick = onImport,
                    contentPadding = HeaderButtonPadding,
                    shape = MaterialTheme.shapes.medium
                ) {
                    HeaderButtonContent(Icons.Outlined.FileDownload, R.string.action_import)
                }
                FilledTonalButton(
                    onClick = onExport,
                    contentPadding = HeaderButtonPadding,
                    shape = MaterialTheme.shapes.medium
                ) {
                    HeaderButtonContent(Icons.Outlined.FileUpload, R.string.action_export)
                }
            }
        }
    }
}

private val HeaderButtonPadding = PaddingValues(horizontal = 8.dp)
private val HeaderButtonGap = 6.dp

@Composable
private fun HeaderButtonContent(icon: ImageVector, @StringRes label: Int) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(4.dp))
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Buttons on one row while each label holds on a line, else the first on a row of its own above the others. */
@Composable
private fun HeaderButtons(content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { buttons, constraints ->
        val gap = HeaderButtonGap.roundToPx()
        val width = constraints.maxWidth
        val rows = if (fitsOnARow(buttons, width, gap)) listOf(buttons) else listOf(buttons.take(1), buttons.drop(1))
        val placed = rows.map { row ->
            val widths = row.map { it.maxIntrinsicWidth(Constraints.Infinity) }
            val spare = width - gap * (row.size - 1) - widths.sum()
            row.mapIndexed { index, button -> button.measure(Constraints.fixedWidth((widths[index] + spare / row.size).coerceAtLeast(0))) }
        }
        val heights = placed.map { row -> row.maxOf { it.height } }
        layout(width, heights.sum()) {
            var y = 0
            placed.forEachIndexed { index, row ->
                var x = 0
                row.forEach { button ->
                    button.placeRelative(x, y)
                    x += button.width + gap
                }
                y += heights[index]
            }
        }
    }
}

private fun fitsOnARow(buttons: List<Measurable>, width: Int, gap: Int): Boolean =
    buttons.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap * (buttons.size - 1) <= width

/** What hiding does, and where the calls with hidden contacts go. */
@Composable
private fun HiddenContactsCard(
    callsKeptOut: Int,
    onCallsKeptOutChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var choice by remember { mutableIntStateOf(callsKeptOut) }
    val options = listOf(
        stringResource(R.string.private_hidden_calls_number_only) to 0,
        stringResource(R.string.private_hidden_calls_kept_out) to CallLogRepository.HIDDEN_CALLS_KEPT_OUT
    )
    val numberOnlySupporting = stringResource(R.string.private_hidden_calls_number_only_supporting)
    val keptOutSupporting = stringResource(R.string.private_hidden_calls_kept_out_supporting)
    AukExpressiveCard(modifier = modifier, title = stringResource(R.string.private_hidden_title), icon = Icons.Outlined.VisibilityOff) {
        Text(
            text = stringResource(R.string.private_hidden_explain),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        AukSelectListItem(
            headline = stringResource(R.string.private_hidden_calls),
            supporting = options.first { it.second == choice }.first,
            leadingIcon = Icons.Outlined.History,
            options = options,
            selectedValue = choice,
            onValueChange = {
                choice = it
                onCallsKeptOutChange(it)
            },
            optionSupporting = { if (it == CallLogRepository.HIDDEN_CALLS_KEPT_OUT) keptOutSupporting else numberOnlySupporting }
        )
    }
}

@Composable
private fun PrivateContactRow(
    contact: Contact,
    isSelected: Boolean,
    isSelecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCall: () -> Unit,
    onToggleHidden: () -> Unit,
    onMove: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val privacy = LocalPrivacyMask.current
    AukListItem(
        headline = privacy.name(contact.name),
        supporting = contact.phoneNumbers.firstOrNull()?.let(privacy::number),
        supporting2 = if (contact.isHidden) stringResource(R.string.private_hidden_badge) else null,
        headlineMaxLines = 2,
        avatarName = contact.name,
        photoUri = contact.photoUri,
        onClick = onClick,
        onLongClick = onLongClick,
        selected = isSelected,
        isCompact = true,
        trailingContent = {
            // The room of the buttons stays, or the rows would move as one is selected.
            if (isSelecting) {
                Spacer(Modifier.height(LocalMinimumInteractiveComponentSize.current))
            } else {
                if (contact.phoneNumbers.isNotEmpty()) {
                    IconButton(onClick = onCall) {
                        Icon(
                            Icons.Outlined.Call,
                            contentDescription = stringResource(R.string.content_desc_call_named, privacy.name(contact.name)),
                            tint = MaterialTheme.callButtonColors.icon
                        )
                    }
                }
                var showMenu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.playback_more_options))
                    }
                    AukDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        AukDropdownMenuItem(
                            text = { Text(stringResource(if (contact.isHidden) R.string.action_unhide else R.string.action_hide)) },
                            onClick = {
                                showMenu = false
                                onToggleHidden()
                            },
                            leadingIcon = {
                                Icon(if (contact.isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, contentDescription = null)
                            }
                        )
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
                                onMove()
                            },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) }
                        )
                        AukDropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete_permanently)) },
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
    )
}

@Composable
private fun PrivateContactsEmpty(isSearching: Boolean, onPick: () -> Unit) {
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
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(if (isSearching) R.string.search_no_results_title else R.string.settings_private_empty),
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
            Button(onClick = onPick, shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Outlined.PersonSearch, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.private_contacts_pick_button))
            }
        }
    }
}

/** In place of the list while hidden contacts wait for the phone's lock. */
@Composable
private fun PrivateContactsLocked(onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                modifier = Modifier.size(72.dp),
                shape = CircleShape,
                color = aukTint(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentColor = aukOnTint(MaterialTheme.colorScheme.primary)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(36.dp))
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.private_locked_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.private_locked_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock, shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Outlined.LockOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.private_unlock))
            }
        }
    }
}

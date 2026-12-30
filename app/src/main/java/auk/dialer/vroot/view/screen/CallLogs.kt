package auk.dialer.vroot.view.screen

import auk.dialer.vroot.modal.data.taggableNumbers
import auk.dialer.vroot.view.components.LocalPrivacyMask
import android.provider.CallLog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.view.components.rememberCurrentDay
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.CallLogViewModel
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.groupedByDay
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.CallLogFilter
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.data.displayLabel
import auk.dialer.vroot.view.components.*
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun CallLogFullScreen(
    navigator: DestinationsNavigator,
    contactId: String? = null,
    phoneNumber: String? = null
) {
    val viewModel: CallLogViewModel = koinActivityViewModel()
    val prefs: PreferenceManager = koinInject()

    LaunchedEffect(Unit) {
        viewModel.fetchLogs()
    }

    val allLogs by viewModel.allCalls.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    // One person's history: a filter for calls with contacts has nothing to sort out, so it is left
    // out, and the Recents filter it shares stands for all calls here.
    val sharedFilter by viewModel.selectedFilter.collectAsState()
    val selectedFilter = if (sharedFilter == CallLogFilter.Contacts) CallLogFilter.All else sharedFilter
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    
    val settingsState by prefs.settingsChanged.collectAsState(initial = 0)

    var selectedEntries by remember { mutableStateOf(setOf<CallLogEntry>()) }
    
    BackHandler(enabled = selectedEntries.isNotEmpty()) {
        selectedEntries = emptySet()
    }
    
    val showButton by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 2
        }
    }
    // Calls go through the shared launcher, which honours the default SIM and each contact's own.
    val callLauncher = rememberCallLauncher()
    val contactsVM: ContactsViewModel = koinActivityViewModel()
    val allContacts by contactsVM.allContacts.collectAsState()

    val callIndex by viewModel.callIndex.collectAsState()
    val filteredLogsByContact = remember(allLogs, callIndex, contactId, phoneNumber) {
        if (contactId == null && phoneNumber == null) allLogs
        else callIndex.callsOf(contactId?.takeIf { it != "null" }, listOfNotNull(phoneNumber))
    }

    val privacy = LocalPrivacyMask.current
    val contactName = remember(filteredLogsByContact, privacy) {
        filteredLogsByContact.firstOrNull { it.name != null && it.name != it.number }?.name?.let { privacy.name(it) }
            ?: phoneNumber?.let { privacy.number(it) }
    }

    AukScaffold(
        headerHeld = selectedEntries.isNotEmpty(),
        topBar = {
            Column {
                AnimatedContent(
                    targetState = selectedEntries.isNotEmpty(),
                    transitionSpec = {
                        (fadeIn() + expandVertically()) togetherWith (fadeOut() + shrinkVertically())
                    },
                    label = "TopBarTransition"
                ) { isSelecting ->
                    if (!isSelecting) {
                        TopAppBar(
                            title = {
                                AukTopBarTitle(
                                    if (contactName != null) stringResource(R.string.call_history_with_contact, contactName) else stringResource(R.string.call_history_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = { navigator.navigateUp() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                                }
                            },
                            colors = aukAccentTopAppBarColors()
                        )
                    } else {
                        BatchCallLogActionBar(
                            selectedCount = selectedEntries.size,
                            deleteCount = selectedEntries.sumOf { it.ids.size },
                            onClearSelection = { selectedEntries = emptySet() },
                            onDelete = {
                                val allIdsToDelete = selectedEntries.flatMap { it.ids }
                                viewModel.deleteCallLogsByIds(allIdsToDelete)
                                selectedEntries = emptySet()
                            },
                            onBlock = {
                                selectedEntries.forEach { entry ->
                                    auk.dialer.vroot.controller.util.BlockedNumbersManager.block(context, entry.number)
                                }
                                selectedEntries = emptySet()
                            },
                            tagNumbers = remember(selectedEntries) { selectedEntries.taggableNumbers() },
                            onTagged = { selectedEntries = emptySet() }
                        )
                    }
                }
                // Part of the header, so it slides away with it rather than staying under the status bar.
                AukAccentFilterBar {
                    items(CallLogFilter.entries - CallLogFilter.Contacts) { filter ->
                        AukFilterChip(filter.displayLabel(), selectedFilter == filter, {
                            _ ->
                            viewModel.setFilter(filter)
                        }, isAllFilter = filter == CallLogFilter.All, onAccentBar = true)
                    }
                }
            }
        },
        floatingActionButton = {
            ScrollToTopButton(
                visible = showButton && selectedEntries.isEmpty(),
                onClick = {
                    scope.launch {
                        listState.scrollBackToTop()
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding.aukExceptBottom()).fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AukLoadingIndicatorView()
                    }
                } else if (filteredLogsByContact.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.History, 
                                contentDescription = null, 
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.call_log_no_history_found), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    val finalLogs = when (selectedFilter) {
                        CallLogFilter.All, CallLogFilter.Contacts -> filteredLogsByContact
                        CallLogFilter.Missed -> filteredLogsByContact.filter { it.type == CallLog.Calls.MISSED_TYPE }
                        CallLogFilter.Incoming -> filteredLogsByContact.filter { it.type == CallLog.Calls.INCOMING_TYPE }
                        CallLogFilter.Outgoing -> filteredLogsByContact.filter { it.type == CallLog.Calls.OUTGOING_TYPE }
                    }

                    if (finalLogs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.call_log_no_filter_match), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        val today = rememberCurrentDay()
                        val groupedLogs = remember(finalLogs, today) { finalLogs.groupedByDay(context) { it.date } }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = aukScrollContentPadding(16.dp, innerPadding),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            groupedLogs.forEach { (header, logsInGroup) ->
                                item {
                                    AukSectionHeader(title = header)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    // Rows of one card, like the recents, so a selected row is shown by the card.
                                    logsInGroup.forEachIndexed { index, lg ->
                                        val isSelected = selectedEntries.any { it.id == lg.id }
                                        AukExpressiveCardSegment(
                                            isFirst = index == 0,
                                            isLast = index == logsInGroup.lastIndex,
                                            selected = isSelected
                                        ) {
                                            CallLogTileSimple(
                                                log = lg,
                                                onClick = {
                                                    if (selectedEntries.isNotEmpty()) {
                                                        selectedEntries = if (selectedEntries.any { it.id == lg.id }) {
                                                            selectedEntries.filter { it.id != lg.id }.toSet()
                                                        } else {
                                                            selectedEntries + lg
                                                        }
                                                    }
                                                },
                                                onLongClick = {
                                                    if (selectedEntries.none { it.id == lg.id }) {
                                                        selectedEntries = selectedEntries + lg
                                                    }
                                                },
                                                onCallClick = {
                                                    val targetContactId = lg.contactId ?: contactId
                                                    callLauncher.dial(lg.number, allContacts.find { it.id == targetContactId })
                                                },
                                                selected = isSelected
                                            )
                                        }
                                    }
                                }
                            }
                            item { Spacer(modifier = Modifier.height(100.dp)) }
                        }
                    }
                }
            }
        }
    }
}

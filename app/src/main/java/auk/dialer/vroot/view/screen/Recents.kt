package auk.dialer.vroot.view.screen

import auk.dialer.vroot.modal.data.taggableNumbers
import auk.dialer.vroot.view.components.rememberContactPageOpener
import auk.dialer.vroot.controller.util.tagFor
import auk.dialer.vroot.view.components.AukFloatingActionButton
import auk.dialer.vroot.view.components.Buttons
import auk.dialer.vroot.view.components.rememberGlassPage
import auk.dialer.vroot.view.components.LocalMainPageBottomInset
import auk.dialer.vroot.view.components.LocalPrivacyMask
import android.Manifest
import android.provider.CallLog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PhoneMissed
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberPermissionState
import auk.dialer.vroot.view.components.rememberCurrentDay
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.SearchableContact
import auk.dialer.vroot.controller.CallLogViewModel
import auk.dialer.vroot.controller.MissedCallNotifier
import androidx.lifecycle.compose.currentStateAsState
import auk.dialer.vroot.controller.util.groupedByDay
import auk.dialer.vroot.view.components.*
import auk.dialer.vroot.view.components.AukTextButton
import auk.dialer.vroot.controller.util.PreferenceManager
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.ContactEditScreenDestination
import com.ramcosta.composedestinations.generated.destinations.DialPadScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.modal.data.CallLogFilter
import auk.dialer.vroot.modal.data.CallLogSort
import auk.dialer.vroot.modal.data.foldedByCaller
import auk.dialer.vroot.modal.data.groupedConsecutive
import auk.dialer.vroot.controller.util.groupedByInitial
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.displayLabel
import auk.dialer.vroot.view.screen.transitions.NoTransitions
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinActivityViewModel

@OptIn(ExperimentalPermissionsApi::class)
@Destination<RootGraph>(style = NoTransitions::class)
@Composable
fun RecentScreen(navController: NavController, navigator: DestinationsNavigator) {
    RecentScreenContent(navController, navigator)
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun RecentScreenContent(
    navController: NavController,
    navigator: DestinationsNavigator,
    onSelectionStateChange: ((Boolean, (@Composable () -> Unit)?) -> Unit)? = null,
    onFilterBarChange: ((@Composable () -> Unit) -> Unit)? = null,
    isShown: Boolean = true
) {
    val permState = rememberPermissionState(Manifest.permission.READ_CALL_LOG)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val viewModel: CallLogViewModel = koinActivityViewModel()
    val prefs = org.koin.compose.koinInject<auk.dialer.vroot.controller.util.PreferenceManager>()
    val contactsViewModel: ContactsViewModel = koinActivityViewModel()
    LaunchedEffect(contactsViewModel, viewModel) {
        contactsViewModel.hiddenNumbers.collect(viewModel::setHiddenNumbers)
    }

    var selectedEntries by remember { mutableStateOf(setOf<CallLogEntry>()) }

    BackHandler(enabled = selectedEntries.isNotEmpty()) {
        selectedEntries = emptySet()
    }

    // The history in sight answers the missed-call notifications: they go once it is seen.
    val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isSeen = isShown && lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    LaunchedEffect(isSeen) {
        if (isSeen) MissedCallNotifier.cancelAll(context)
    }

    val showButton by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 3
        }
    }
    val selectedFilter by viewModel.selectedFilter.collectAsState()

    val isSelecting = selectedEntries.isNotEmpty()
    val copyToClipboard = rememberClipboardCopy()
    val singleSelected = if (selectedEntries.size == 1) selectedEntries.first() else null
    val isUnsaved = singleSelected != null && singleSelected.number.isNotEmpty() && (singleSelected.contactId == null || singleSelected.name == null || singleSelected.name == singleSelected.number)

    val batchActionBar: @Composable () -> Unit = {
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
            onTagged = { selectedEntries = emptySet() },
            onAddContact = if (singleSelected != null && isUnsaved) {
                {
                    navigator.navigate(
                        ContactEditScreenDestination(
                            initialPhone = singleSelected.number
                        )
                    )
                    selectedEntries = emptySet()
                }
            } else null,
            onCopy = if (singleSelected != null && singleSelected.number.isNotEmpty()) {
                {
                    copyToClipboard(singleSelected.number)
                    Toast.makeText(context, R.string.number_copied_toast, Toast.LENGTH_SHORT).show()
                    selectedEntries = emptySet()
                }
            } else null
        )
    }

    LaunchedEffect(isSelecting, selectedEntries.size) {
        onSelectionStateChange?.invoke(isSelecting, if (isSelecting) batchActionBar else null)
    }

    val filterChipsRow: @Composable () -> Unit = {
        val sort by viewModel.sortOrder.collectAsState()
        var showSortSheet by remember { mutableStateOf(false) }
        if (showSortSheet) {
            SortChoiceSheet(
                title = stringResource(R.string.call_sort_title),
                choices = callLogSortChoices(),
                selected = sort,
                onSelect = viewModel::setSortOrder,
                onDismissRequest = { showSortSheet = false }
            )
        }
        AukAccentFilterBar {
            item {
                AukSortChip(callLogSortChoices().first { it.value == sort }.label) { showSortSheet = true }
            }
            items(CallLogFilter.entries) { filter ->
                AukFilterChip(
                    label = filter.displayLabel(),
                    selected = selectedFilter == filter,
                    onClick = { _ -> viewModel.setFilter(filter) },
                    isAllFilter = filter == CallLogFilter.All,
                    onAccentBar = true
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        onFilterBarChange?.invoke(filterChipsRow)
    }

    val headerSearch = rememberHeaderSearchState()
    val glassPage = rememberGlassPage()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            // When hosted by MainScreen the filter bar and selection action bar are shown by its own
            // collapsing header instead, so the whole header collapses together on scroll.
            if (onSelectionStateChange == null) {
                AnimatedContent(
                    targetState = isSelecting,
                    transitionSpec = {
                        (fadeIn() + expandVertically()) togetherWith (fadeOut() + shrinkVertically())
                    },
                    label = "TopBarTransition"
                ) { selecting ->
                    if (!selecting) {
                        TopBar(
                            navigator,
                            navigationTabLabel(PreferenceManager.TAB_RECENTS),
                            headerSearch,
                            filters = filterChipsRow
                        )
                    } else {
                        batchActionBar()
                    }
                }
            }
        },
        floatingActionButton = {
            glassPage.Buttons {
                Column(
                    modifier = Modifier.padding(bottom = LocalMainPageBottomInset.current),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(ScrollToTopFabGap)
                ) {
                    ScrollToTopButton(
                        visible = showButton && selectedEntries.isEmpty(),
                        onClick = {
                            scope.launch {
                                listState.scrollBackToTop()
                            }
                        }
                    )
                    if (selectedEntries.isEmpty()) {
                        AukFloatingActionButton(
                            onClick = { navigator.navigate(DialPadScreenDestination()) },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Icon(Icons.Default.Dialpad, stringResource(R.string.content_desc_dialpad))
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        HeaderSearchContent(headerSearch, navigator, Modifier.padding(innerPadding).fillMaxSize().then(glassPage.contentModifier)) {
            Box(modifier = Modifier.fillMaxSize()) {
                CallLogFullContent(
                    navigator = navigator,
                    isGranted = permState.status == PermissionStatus.Granted,
                    onRequestPermission = { permState.launchPermissionRequest() },
                    listState = listState,
                    selectedEntries = selectedEntries,
                    onToggleSelection = { entry ->
                        selectedEntries = if (selectedEntries.any { it.id == entry.id }) {
                            selectedEntries.filter { it.id != entry.id }.toSet()
                        } else {
                            selectedEntries + entry
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoriteCircleItem(
    contact: Contact,
    isEditing: Boolean = false,
    isDragging: Boolean = false,
    displayOrder: Int = 0,
    onUnfavorite: () -> Unit = {},
    onLongClick: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.width(76.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            AukAvatar(
                name = contact.name,
                photoUri = contact.photoUri,
                modifier = Modifier
                    .size(64.dp)
                    .aukWiggle(isEditing && !isDragging)
                    // Being edited, a long press is the row's, to carry the favorite elsewhere.
                    .then(
                        if (isEditing) Modifier
                        else Modifier.clip(aukAvatarStyle().shape).combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    )
            )

            if (isEditing) {
                Surface(
                    onClick = onUnfavorite,
                    modifier = Modifier.size(22.dp).offset(x = 4.dp, y = (-4).dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    shadowElevation = 2.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Remove, stringResource(R.string.content_desc_remove_favorite), modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
        Text(
            text = LocalPrivacyMask.current.name(
                contact.name,
                auk.dialer.vroot.controller.util.ContactUtils.formatContactName(contact.name, displayOrder).split(" ").firstOrNull() ?: ""
            ),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun AddFavoriteDialog(
    allContacts: List<SearchableContact>,
    onDismissRequest: () -> Unit,
    onContactSelected: (Contact) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val availableContacts = remember(allContacts, searchQuery) {
        allContacts
            .filter { !it.contact.isFavorite && (searchQuery.isBlank() || it.matches(searchQuery)) }
            .map { it.contact }
    }

    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.favorites_add_title),
        icon = Icons.Default.Star,
        dismissAction = AukDialogAction(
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
        if (availableContacts.isEmpty()) {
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
                availableContacts.take(40).forEach { contact ->
                    AukListItem(
                        headline = privacy.name(contact.name),
                        supporting = contact.phoneNumbers.firstOrNull()?.let { privacy.number(it) } ?: "",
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallLogFullContent(
    navigator: DestinationsNavigator,
    isGranted: Boolean,
    onRequestPermission: () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    selectedEntries: Set<CallLogEntry>,
    onToggleSelection: (CallLogEntry) -> Unit
) {
    if (isGranted) {
        val viewModel: CallLogViewModel = koinActivityViewModel()
        val contactsVM: ContactsViewModel = koinActivityViewModel()
        val contactPage = rememberContactPageOpener(navigator)
        val prefs = org.koin.compose.koinInject<auk.dialer.vroot.controller.util.PreferenceManager>()
        val settingsState by prefs.settingsChanged.collectAsState()
        ListScrollHaptics(listState, prefs)

        LaunchedEffect(Unit) {
            viewModel.fetchLogs()
            contactsVM.loadContacts()
        }

        // Single calls, filtered before they are folded: a row of back-to-back calls can mix a missed
        // call with an answered one, and each filter has to see every call in it.
        val logs by viewModel.allCalls.collectAsState()
        val allContacts by contactsVM.allContacts.collectAsState()
        val tagStore = org.koin.compose.koinInject<auk.dialer.vroot.controller.util.NumberTagStore>()
        val numberTags by tagStore.tags.collectAsState()
        LaunchedEffect(tagStore) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { tagStore.load() } }
        val companies = remember(allContacts) {
            allContacts.mapNotNull { contact -> contact.company?.takeIf { it.isNotBlank() }?.let { contact.id to it } }.toMap()
        }

        val mergeFavorites = remember(settingsState) {
            prefs.getBoolean(auk.dialer.vroot.controller.util.PreferenceManager.KEY_MERGE_FAVORITES_RECENTS, true)
        }
        val favorites = remember(allContacts, settingsState, mergeFavorites) {
            if (!mergeFavorites) {
                emptyList()
            } else {
                val favContacts = allContacts.filter { it.isFavorite }
                val order = prefs.getFavoritesOrder()
                favContacts.sortedWith(compareBy<Contact> { contact ->
                    val index = order.indexOf(contact.id)
                    if (index != -1) index else Int.MAX_VALUE
                }.thenBy { it.name })
            }
        }
        var isEditingFavorites by remember { mutableStateOf(false) }
        var isFavoritesCollapsed by remember(settingsState) {
            mutableStateOf(prefs.getBoolean(auk.dialer.vroot.controller.util.PreferenceManager.KEY_RECENTS_FAVORITES_COLLAPSED, false))
        }
        var showAddFavoriteDialog by remember { mutableStateOf(false) }

        val favRowState = rememberLazyListState()
        val favItems = remember { mutableStateListOf<Contact>() }
        LaunchedEffect(favorites) {
            val atStart = favRowState.firstVisibleItemIndex == 0 && favRowState.firstVisibleItemScrollOffset == 0
            favItems.syncWith(favorites)
            // A lazy row keeps the item it showed first in place when the order changes, which would
            // leave a favourite moved to the front scrolled off to the left.
            if (atStart) favRowState.scrollToItem(0)
        }

        val rowDragDropState = rememberRowDragDropState(favRowState) { from, to ->
            favItems.add(to, favItems.removeAt(from))
        }
        LaunchedEffect(rowDragDropState) {
            while (true) {
                val diff = rowDragDropState.scrollChannel.receive()
                favRowState.scrollBy(diff)
            }
        }

        val isLoading by viewModel.isLoading.collectAsState()
        val selectedFilter by viewModel.selectedFilter.collectAsState()
        val sort by viewModel.sortOrder.collectAsState()
        // Nothing left to edit once the last favorite goes: the next one added must not arrive wiggling.
        LaunchedEffect(selectedFilter, mergeFavorites, favorites.isEmpty()) {
            isEditingFavorites = false
        }
        // Another filter is another list, read from its top: kept where the last one was scrolled to,
        // its first calls would sit hidden above the screen.
        var shownFilter by remember { mutableStateOf(selectedFilter to sort) }
        LaunchedEffect(selectedFilter, sort) {
            if (selectedFilter to sort != shownFilter) {
                shownFilter = selectedFilter to sort
                listState.scrollToItem(0)
            }
        }
        val context = LocalContext.current
        val callLauncher = rememberCallLauncher()
        val blockLogVisibility = prefs.getInt(auk.dialer.vroot.controller.util.PreferenceManager.KEY_BLOCK_LOG_VISIBILITY, 0)
        val displayOrder = remember(settingsState) { prefs.getInt(auk.dialer.vroot.controller.util.PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, 0) }

        val filteredLogs = remember(logs, selectedFilter, blockLogVisibility, sort) {
            val baseLogs = if (blockLogVisibility == 0) logs.filter { !it.isBlocked } else logs

            when (selectedFilter) {
                CallLogFilter.All -> baseLogs
                CallLogFilter.Missed -> baseLogs.filter { it.type == CallLog.Calls.MISSED_TYPE }
                CallLogFilter.Incoming -> baseLogs.filter { it.type == CallLog.Calls.INCOMING_TYPE }
                CallLogFilter.Outgoing -> baseLogs.filter { it.type == CallLog.Calls.OUTGOING_TYPE }
                CallLogFilter.Contacts -> baseLogs.filter { it.contactId != null }
            }.let { calls ->
                when (sort) {
                    CallLogSort.Newest -> calls.groupedConsecutive()
                    CallLogSort.Oldest -> calls.asReversed().groupedConsecutive()
                    // The sort is stable: callers called as often stay newest first.
                    CallLogSort.MostCalled -> calls.foldedByCaller().sortedByDescending { it.count }
                    CallLogSort.Name -> calls.foldedByCaller()
                }
            }
        }

        val today = rememberCurrentDay()
        val sortByLastName = rememberSortByLastName()
        val groupedLogs = remember(filteredLogs, today, sort, sortByLastName) {
            when (sort) {
                CallLogSort.Newest, CallLogSort.Oldest -> filteredLogs.groupedByDay(context) { it.date }
                // One list under no header: the order is the point, not a day or a letter.
                CallLogSort.MostCalled -> if (filteredLogs.isEmpty()) emptyMap() else mapOf("" to filteredLogs)
                CallLogSort.Name -> filteredLogs.groupedByInitial(sortByLastName)
            }
        }

        val pullToRefreshState = rememberPullToRefreshState()

        if (showAddFavoriteDialog) {
            val searchableContacts by contactsVM.searchableContacts.collectAsState()
            AddFavoriteDialog(
                allContacts = searchableContacts,
                onDismissRequest = { showAddFavoriteDialog = false },
                onContactSelected = { contact ->
                    contactsVM.toggleFavorite(contact)
                }
            )
        }

        PullToRefreshBox(
            isRefreshing = isLoading && logs.isNotEmpty(),
            onRefresh = {
                viewModel.fetchLogs()
                contactsVM.fetchContacts()
            },
            modifier = Modifier.fillMaxSize(),
            state = pullToRefreshState,
            indicator = {
                AukPullToRefreshIndicator(
                    state = pullToRefreshState,
                    isRefreshing = isLoading && logs.isNotEmpty()
                )
            }
        ) {
            if (isLoading && logs.isEmpty()) {
                AukLoadingIndicatorView(modifier = Modifier.fillMaxSize())
            } else if (filteredLogs.isEmpty() && (favorites.isEmpty() || selectedFilter != CallLogFilter.All)) {
                EmptyCallLogsState()
            } else {
                val showFavorites = favorites.isNotEmpty() && selectedFilter == CallLogFilter.All
                val callLogIcons = rememberCallLogTileIcons()
                Column(modifier = Modifier.fillMaxSize()) {

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = mainPagePadding(top = 8.dp, bottom = 100.dp)
                    ) {
                        if (showFavorites) {
                            item(key = "favorites", contentType = "favorites") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        // Not while reordering: folding the row away mid-edit would hide what is being moved.
                                        modifier = Modifier.clickable(enabled = !isEditingFavorites) {
                                            val newCollapsed = !isFavoritesCollapsed
                                            isFavoritesCollapsed = newCollapsed
                                            prefs.setBoolean(auk.dialer.vroot.controller.util.PreferenceManager.KEY_RECENTS_FAVORITES_COLLAPSED, newCollapsed)
                                        }
                                    ) {
                                        Text(
                                            text = stringResource(R.string.recents_favorites),
                                            style = MaterialTheme.typography.labelLargeEmphasized,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (isFavoritesCollapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                                            contentDescription = stringResource(if (isFavoritesCollapsed) R.string.favorites_expand else R.string.favorites_collapse),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    if (isEditingFavorites) {
                                        AukTextButton(onClick = { isEditingFavorites = false }) {
                                            Text(
                                                text = stringResource(R.string.action_done),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                AnimatedVisibility(visible = !isFavoritesCollapsed) {
                                    LazyRow(
                                        state = favRowState,
                                        // Scrolling the row would take the finger from the favorite it carries.
                                        userScrollEnabled = rowDragDropState.draggingItemIndex == null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp)
                                            .then(
                                                if (isEditingFavorites) {
                                                    Modifier.pointerInput(rowDragDropState) {
                                                        detectDragGesturesAfterLongPress(
                                                            onDragStart = { offset -> rowDragDropState.onDragStart(offset) },
                                                            onDrag = { change, offset ->
                                                                change.consume()
                                                                rowDragDropState.onDrag(offset)
                                                            },
                                                            onDragEnd = {
                                                                rowDragDropState.onDragInterrupted()
                                                                prefs.setFavoritesOrder(favItems.map { it.id })
                                                            },
                                                            onDragCancel = { rowDragDropState.onDragInterrupted() }
                                                        )
                                                    }
                                                } else {
                                                    Modifier
                                                }
                                            ),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        itemsIndexed(favItems, key = { _, c -> c.id }) { index, contact ->
                                            val dragging = index == rowDragDropState.draggingItemIndex
                                            val itemModifier = if (dragging) {
                                                Modifier
                                                    .zIndex(1f)
                                                    .graphicsLayer {
                                                        translationX = rowDragDropState.draggingItemOffset.x
                                                        scaleX = 1.08f
                                                        scaleY = 1.08f
                                                    }
                                            } else {
                                                Modifier.animateItem()
                                            }
                                            FavoriteCircleItem(
                                                modifier = itemModifier,
                                                contact = contact,
                                                isEditing = isEditingFavorites,
                                                isDragging = dragging,
                                                displayOrder = displayOrder,
                                                onUnfavorite = { contactsVM.toggleFavorite(contact) },
                                                onLongClick = { isEditingFavorites = true },
                                                onClick = {
                                                    callLauncher.dial("", contact)
                                                }
                                            )
                                        }
                                        if (!isEditingFavorites) {
                                            item {
                                                Column(
                                                    modifier = Modifier
                                                        .width(76.dp)
                                                        .clickable { showAddFavoriteDialog = true },
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Surface(
                                                        modifier = Modifier.size(64.dp),
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        contentColor = MaterialTheme.colorScheme.primary
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(Icons.Default.Add, stringResource(R.string.favorites_add_button), modifier = Modifier.size(28.dp))
                                                        }
                                                    }
                                                    Text(
                                                        text = stringResource(R.string.favorites_add_button),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        textAlign = TextAlign.Center,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }

                        groupedLogs.entries.forEachIndexed { groupIndex, (header, logsInGroup) ->
                            if (header.isNotEmpty()) {
                                item(key = "header:$header", contentType = "header") {
                                    val hasItemAbove = groupIndex > 0 || showFavorites
                                    AukSectionHeader(
                                        title = header,
                                        modifier = Modifier.padding(top = if (hasItemAbove) 4.dp else 0.dp)
                                    )
                                }
                            }
                            itemsIndexed(
                                logsInGroup,
                                key = { _, lg -> lg.id },
                                contentType = { _, _ -> "call" }
                            ) { index, lg ->
                                val isLast = index == logsInGroup.lastIndex
                                AukExpressiveCardSegment(
                                    isFirst = index == 0,
                                    isLast = isLast,
                                    isCompact = true,
                                    selected = selectedEntries.any { it.id == lg.id },
                                    modifier = Modifier
                                        .padding(horizontal = MainPageSideMargin)
                                        .padding(bottom = if (isLast) 8.dp else 0.dp)
                                ) {
                                    // Worked out here, where the settings are already followed, rather than
                                    // each row following them on its own.
                                    val isFavorite = remember(lg.contactId, lg.number, settingsState) {
                                        val favoriteNumber = lg.contactId?.let { prefs.getFavoriteNumber(it) }
                                        auk.dialer.vroot.controller.util.areNumbersEqual(lg.number, favoriteNumber)
                                    }
                                    CallLogTile(
                                        log = lg,
                                        displayOrder = displayOrder,
                                        isFavorite = isFavorite,
                                        icons = callLogIcons,
                                        company = lg.contactId?.let { companies[it] },
                                        tag = if (lg.contactId == null) {
                                            remember(lg.number, numberTags) { numberTags?.tagFor(lg.number) }
                                        } else {
                                            null
                                        },
                                        onTileClick = { log ->
                                            if (selectedEntries.isNotEmpty()) {
                                                onToggleSelection(log)
                                            } else if (log.number.isNotEmpty()) {
                                                contactPage.open(log.contactId ?: "null", log.number)
                                            }
                                        },
                                        onButtonClick = { log ->
                                            val contact = allContacts.find { it.id == log.contactId }
                                            callLauncher.dial(log.number, contact)
                                        },
                                        onLongClick = { log ->
                                            onToggleSelection(log)
                                        },
                                        selected = selectedEntries.any { it.id == lg.id }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        PermissionDeniedView(
            icon = Icons.Default.Call,
            title = stringResource(R.string.recents_permission_title),
            description = stringResource(R.string.recents_permission_description),
            onGrantClick = onRequestPermission
        )
    }
}

@Composable
fun EmptyCallLogsState() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.size(120.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    modifier = Modifier.size(64.dp),
                    imageVector = Icons.AutoMirrored.Filled.PhoneMissed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.recents_empty_call_log),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.empty_state_try_clearing_filters),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)
        )
    }
}
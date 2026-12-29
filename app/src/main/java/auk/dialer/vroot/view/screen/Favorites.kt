package auk.dialer.vroot.view.screen

import auk.dialer.vroot.view.theme.callButtonColors
import auk.dialer.vroot.view.theme.LocalAccentTextColor
import auk.dialer.vroot.view.components.MainPageSideMargin
import auk.dialer.vroot.view.components.LocalHeaderInset
import auk.dialer.vroot.view.components.mainPagePadding
import auk.dialer.vroot.view.components.mainPageBottom
import auk.dialer.vroot.view.components.rememberContactPageOpener
import auk.dialer.vroot.view.components.LocalPrivacyMask
import android.Manifest
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.rounded.Call
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation.NavController
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberPermissionState
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallLogViewModel
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.nameCollator
import auk.dialer.vroot.controller.util.subtitle
import auk.dialer.vroot.modal.data.FavoritesLayout
import auk.dialer.vroot.modal.data.FavoritesSort
import auk.dialer.vroot.view.components.AukExpressiveCardSegment
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.FavoritesSortSheet
import auk.dialer.vroot.modal.data.sortingLastName
import auk.dialer.vroot.view.components.SortOnlyFilterBar
import auk.dialer.vroot.view.components.favoritesSortChoices
import auk.dialer.vroot.view.components.rememberSortByLastName
import auk.dialer.vroot.view.components.rememberTabSort
import auk.dialer.vroot.controller.util.ContactUtils
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.view.components.PermissionDeniedView
import auk.dialer.vroot.view.components.AukAvatar
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.components.navigationTabLabel
import auk.dialer.vroot.view.components.rememberCallLauncher
import auk.dialer.vroot.view.components.rememberGridDragDropState
import auk.dialer.vroot.view.components.aukWiggle
import auk.dialer.vroot.view.components.AukTextButton
import auk.dialer.vroot.view.screen.transitions.NoTransitions
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

@OptIn(ExperimentalPermissionsApi::class)
@Destination<RootGraph>(style = NoTransitions::class)
@Composable
fun FavoritesScreen(navController: NavController, navigator: DestinationsNavigator) {
    FavoritesScreenContent(navController, navigator)
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun FavoritesScreenContent(
    navController: NavController,
    navigator: DestinationsNavigator,
    showTopBar: Boolean = true,
    onFilterBarChange: ((@Composable () -> Unit) -> Unit)? = null
) {
    LaunchedEffect(Unit) {
        onFilterBarChange?.invoke {
            val current = rememberTabSort(PreferenceManager.KEY_FAVORITES_SORT_ORDER, FavoritesSort.entries)
            val layout = rememberTabSort(PreferenceManager.KEY_FAVORITES_LAYOUT, FavoritesLayout.entries)
            SortOnlyFilterBar(favoritesSortChoices().first { it.value == current.value }.label) { dismiss ->
                FavoritesSortSheet(current.value, current.set, layout.value, layout.set, dismiss)
            }
        }
    }
    val permState = rememberPermissionState(Manifest.permission.READ_CONTACTS)
    val isGranted = permState.status == PermissionStatus.Granted

    val headerSearch = rememberHeaderSearchState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (showTopBar) {
                TopBar(navigator, navigationTabLabel(PreferenceManager.TAB_FAVORITES), headerSearch)
            }
        },
        contentWindowInsets = WindowInsets(0)
    ) { innerPadding ->
        HeaderSearchContent(headerSearch, navigator, Modifier.padding(innerPadding).fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (!isGranted) {
                    PermissionDeniedView(
                        icon = Icons.Default.Star,
                        title = stringResource(R.string.favorites_permission_title),
                        description = stringResource(R.string.favorites_permission_description),
                        onGrantClick = { permState.launchPermissionRequest() }
                    )
                } else {
                    FavoritesGridContent(navigator)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoritesGridContent(navigator: DestinationsNavigator) {
    val contactsVM: ContactsViewModel = koinActivityViewModel()
    val contactPage = rememberContactPageOpener(navigator)
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()
    val allContacts by contactsVM.allContacts.collectAsState()
    val callLauncher = rememberCallLauncher()
    val gridState = rememberLazyGridState()
    val view = LocalView.current

    LaunchedEffect(Unit) {
        contactsVM.loadContacts()
    }

    val displayOrder = remember(settingsState) {
        prefs.getInt(PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, 0)
    }

    val sort = rememberTabSort(PreferenceManager.KEY_FAVORITES_SORT_ORDER, FavoritesSort.entries)
    val sortByLastName = rememberSortByLastName()
    val callLogVM: CallLogViewModel = koinActivityViewModel()
    val calls by callLogVM.allCalls.collectAsState()
    LaunchedEffect(sort.value) {
        if (sort.value == FavoritesSort.MostCalled) callLogVM.fetchLogs()
    }

    val favorites = remember(allContacts, settingsState, sort.value, sortByLastName, calls) {
        val favContacts = allContacts.filter { it.isFavorite }
        val collator = nameCollator()
        when (sort.value) {
            FavoritesSort.Manual -> {
                val order = prefs.getFavoritesOrder()
                favContacts.sortedWith(compareBy<Contact> { contact ->
                    val index = order.indexOf(contact.id)
                    if (index != -1) index else Int.MAX_VALUE
                }.thenBy { it.name })
            }
            FavoritesSort.Name -> favContacts.sortedWith(compareBy(collator) { if (sortByLastName) it.sortingLastName() else it.name })
            FavoritesSort.MostCalled -> {
                val callCount = calls.groupingBy { it.contactId }.eachCount()
                favContacts.sortedWith(compareByDescending<Contact> { callCount[it.id] ?: 0 }.thenBy(collator) { it.name })
            }
        }
    }
    val layout = rememberTabSort(PreferenceManager.KEY_FAVORITES_LAYOUT, FavoritesLayout.entries)
    // Rows have no dragging: the order of a grid is set by moving its pictures.
    val canReorder = sort.value == FavoritesSort.Manual && layout.value == FavoritesLayout.Grid

    val items = remember { mutableStateListOf<Contact>() }
    LaunchedEffect(favorites) { items.syncWith(favorites) }

    var isEditing by remember { mutableStateOf(false) }
    LaunchedEffect(items.isEmpty(), canReorder) {
        if (items.isEmpty() || !canReorder) isEditing = false
    }

    val dragDropState = rememberGridDragDropState(gridState) { from, to ->
        items.add(to, items.removeAt(from))
    }
    LaunchedEffect(dragDropState) {
        while (true) {
            val diff = dragDropState.scrollChannel.receive()
            gridState.scrollBy(diff)
        }
    }

    if (items.isEmpty()) {
        EmptyFavoritesState()
        return
    }

    if (layout.value == FavoritesLayout.List) {
        FavoritesList(items, displayOrder, navigator)
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(LocalHeaderInset.current)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isEditing) {
                    stringResource(R.string.favorites_drag_to_reorder)
                } else {
                    stringResource(R.string.recents_favorites)
                },
                style = MaterialTheme.typography.labelLarge,
                color = LocalAccentTextColor.current,
                fontWeight = FontWeight.Bold
            )
            if (canReorder) {
                AukTextButton(onClick = {
                    if (isEditing) prefs.setFavoritesOrder(items.map { it.id })
                    isEditing = !isEditing
                }) {
                    Text(
                        text = if (isEditing) stringResource(R.string.action_done) else stringResource(R.string.action_edit),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(4),
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isEditing) {
                        Modifier.pointerInput(dragDropState) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { offset -> dragDropState.onDragStart(offset) },
                                onDrag = { change, offset ->
                                    change.consume()
                                    dragDropState.onDrag(offset)
                                },
                                onDragEnd = {
                                    dragDropState.onDragInterrupted()
                                    prefs.setFavoritesOrder(items.map { it.id })
                                },
                                onDragCancel = { dragDropState.onDragInterrupted() }
                            )
                        }
                    } else {
                        Modifier
                    }
                ),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = mainPageBottom(100.dp)),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(items, key = { _, contact -> contact.id }) { index, contact ->
                val dragging = index == dragDropState.draggingItemIndex
                val itemModifier = if (dragging) {
                    Modifier
                        .zIndex(1f)
                        .graphicsLayer {
                            translationX = dragDropState.draggingItemOffset.x
                            translationY = dragDropState.draggingItemOffset.y
                            scaleX = 1.05f
                            scaleY = 1.05f
                        }
                } else {
                    Modifier.animateItem()
                }
                FavoriteGridItem(
                    modifier = itemModifier,
                    contact = contact,
                    displayOrder = displayOrder,
                    isEditing = isEditing,
                    isDragging = dragging,
                    onUnfavorite = { contactsVM.toggleFavorite(contact) },
                    onOpen = { contactPage.open(contact.id) },
                    onCall = {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        callLauncher.dial("", contact)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteGridItem(
    contact: Contact,
    displayOrder: Int,
    isEditing: Boolean,
    isDragging: Boolean,
    onUnfavorite: () -> Unit,
    onOpen: () -> Unit,
    onCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            AukAvatar(
                name = contact.name,
                photoUri = contact.photoUri,
                textStyle = MaterialTheme.typography.headlineSmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .aukWiggle(isEditing && !isDragging)
                    .combinedClickable(
                        enabled = !isEditing,
                        onClick = onOpen,
                        onLongClick = onCall
                    )
            )

            if (isEditing) {
                Surface(
                    onClick = onUnfavorite,
                    modifier = Modifier.size(22.dp).offset(x = 6.dp, y = (-6).dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    shadowElevation = 2.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Remove,
                            contentDescription = stringResource(R.string.content_desc_remove_favorite),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        Text(
            text = LocalPrivacyMask.current.name(contact.name, ContactUtils.formatContactName(contact.name, displayOrder)),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun FavoritesList(items: List<Contact>, displayOrder: Int, navigator: DestinationsNavigator) {
    val callLauncher = rememberCallLauncher()
    val contactPage = rememberContactPageOpener(navigator)
    val privacy = LocalPrivacyMask.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = mainPagePadding(top = 8.dp, bottom = 100.dp)
    ) {
        itemsIndexed(items, key = { _, contact -> contact.id }) { index, contact ->
            val isLast = index == items.lastIndex
            AukExpressiveCardSegment(
                isFirst = index == 0,
                isLast = isLast,
                isCompact = true,
                modifier = Modifier
                    .padding(horizontal = MainPageSideMargin)
                    .padding(bottom = if (isLast) 8.dp else 0.dp)
            ) {
                AukListItem(
                    headline = privacy.name(contact.name, ContactUtils.formatContactName(contact.name, displayOrder)),
                    supporting = contact.subtitle?.let(privacy::text),
                    headlineMaxLines = 2,
                    avatarName = contact.name,
                    photoUri = contact.photoUri,
                    onClick = { contactPage.open(contact.id) },
                    isCompact = true,
                    trailingContent = {
                        IconButton(onClick = { callLauncher.dial("", contact) }) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = stringResource(R.string.action_call),
                                tint = MaterialTheme.callButtonColors.icon,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun EmptyFavoritesState() {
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
                    imageVector = Icons.Default.StarBorder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.favorites_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.favorites_empty_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)
        )
    }
}

/**
 * Brings a favourites row being shown, and dragged, in line with [favorites]. The order counts too:
 * the Favourites tab and the Recents row each keep their own copy, and either may reorder them.
 */
internal fun SnapshotStateList<Contact>.syncWith(favorites: List<Contact>) {
    if (map { it.id } != favorites.map { it.id }) {
        clear()
        addAll(favorites)
    } else {
        favorites.forEachIndexed { index, contact -> this[index] = contact }
    }
}

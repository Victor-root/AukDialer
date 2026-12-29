package auk.dialer.vroot.view.screen

import auk.dialer.vroot.view.theme.callButtonColors
import auk.dialer.vroot.view.components.LocalPrivacyMask
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberPermissionState
import auk.dialer.vroot.controller.util.unbroken
import auk.dialer.vroot.controller.util.subtitle
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import auk.dialer.vroot.view.components.*
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

/** The screen's own [content], or the contacts matching [search] while it is open. */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun HeaderSearchContent(
    search: HeaderSearchState,
    navigator: DestinationsNavigator,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) = HeaderSearchContent(
    search = search,
    modifier = modifier,
    results = {
        val permState = rememberPermissionState(Manifest.permission.READ_CONTACTS)
        ContactSearchResults(
            query = search.query,
            navigator = navigator,
            isGranted = permState.status == PermissionStatus.Granted,
            onRequestPermission = { permState.launchPermissionRequest() }
        )
    },
    content = content
)

/** The screen's own [content], or the [results] of [search] while it is open. */
@Composable
fun HeaderSearchContent(
    search: HeaderSearchState,
    modifier: Modifier = Modifier,
    results: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    // The screen's own content stays built under the results, out of sight, touch and accessibility:
    // replaced by them, it was built again whole as the search closed, every tab of the main screen
    // in one frame.
    val transition = updateTransition(search.expanded, label = "HeaderSearchContent")
    val contentAlpha by transition.animateFloat(
        transitionSpec = { spring(stiffness = Spring.StiffnessMediumLow) },
        label = "HeaderSearchContentAlpha"
    ) { searching -> if (searching) 0f else 1f }
    // While the search is open or on its way, the content keeps the size it had without it, at the
    // bottom: the header growing and shrinking around it otherwise measured every tab again in each
    // frame of its animation.
    val heldConstraints = remember { arrayOfNulls<Constraints>(1) }
    Box(modifier) {
        Layout(
            content = {
                Box(
                    Modifier
                        .graphicsLayer { alpha = contentAlpha }
                        .then(if (search.expanded) Modifier.clearAndSetSemantics {} else Modifier)
                ) {
                    content()
                    if (search.expanded) TouchBlocker()
                }
            },
            modifier = Modifier.fillMaxSize()
        ) { measurables, constraints ->
            val held = heldConstraints[0]
            val searching = transition.currentState || transition.targetState
            val used = if (searching && held != null && held.maxWidth == constraints.maxWidth) held else constraints
            heldConstraints[0] = used
            val placeable = measurables.first().measure(Constraints.fixed(used.maxWidth, used.maxHeight))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(0, constraints.maxHeight - placeable.height)
            }
        }
        transition.AnimatedVisibility(visible = { it }, enter = fadeIn(), exit = fadeOut()) { results() }
    }
    // After the content, so it comes before the content's own when Back is pressed.
    BackHandler(enabled = search.expanded) { search.close() }
}

@Composable
private fun ContactSearchResults(
    query: String,
    navigator: DestinationsNavigator,
    isGranted: Boolean,
    onRequestPermission: () -> Unit
) {
    if (!isGranted) {
        PermissionDeniedView(
            icon = Icons.Default.Person,
            title = stringResource(R.string.search_contacts_permission_title),
            description = stringResource(R.string.search_contacts_permission_description),
            onGrantClick = onRequestPermission
        )
        return
    }

    val contactsVM: ContactsViewModel = koinActivityViewModel()
    val contacts by contactsVM.searchableContacts.collectAsState()
    val isLoading by contactsVM.isLoading.collectAsState()
    // Reached straight from a permission grant here, nothing else will have loaded them.
    LaunchedEffect(Unit) { contactsVM.fetchContacts() }
    val prefs = koinInject<PreferenceManager>()
    val callLauncher = rememberCallLauncher()
    val contactPage = rememberContactPageOpener(navigator)
    val settingsState by prefs.settingsChanged.collectAsState()
    val roundness = remember(settingsState) { prefs.getInt(PreferenceManager.KEY_CARD_ROUNDNESS, 28) }
    val listState = rememberLazyListState()

    val filteredContacts = remember(query, contacts) {
        if (query.isBlank()) emptyList()
        else contacts.asSequence().filter { it.matches(query) }.take(50).map { it.contact to it.numberFound(query) }.toList()
    }
    // Numbers that are no contact, found by their tag.
    val tagStore = koinInject<NumberTagStore>()
    val numberTags by tagStore.tags.collectAsState()
    LaunchedEffect(tagStore) { withContext(Dispatchers.IO) { tagStore.load() } }
    val taggedNumbers = remember(query, numberTags) {
        val now = System.currentTimeMillis()
        if (query.isBlank()) emptyList()
        else numberTags.orEmpty().filter { it.isActive(now) && it.label.contains(query.trim(), ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f)) {
            AnimatedContent(
                targetState = when {
                    isLoading && contacts.isEmpty() -> 0
                    query.isBlank() -> 1
                    filteredContacts.isEmpty() && taggedNumbers.isEmpty() -> 2
                    else -> 3
                },
                transitionSpec = {
                    fadeIn() togetherWith fadeOut()
                },
                label = "SearchContentState"
            ) { state ->
                when (state) {
                    0 -> AukLoadingIndicatorView()
                    1 -> SearchPrompt(
                        title = stringResource(R.string.search_contacts_title),
                        hint = stringResource(R.string.search_type_to_start)
                    )
                    2 -> SearchEmptyState(hint = stringResource(R.string.search_no_results_hint))
                    3 -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = mainPagePadding(top = 0.dp, bottom = 100.dp)
                        ) {
                            if (filteredContacts.isNotEmpty()) item {
                                AukSectionHeader(title = stringResource(R.string.search_results_header), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            }

                            itemsIndexed(filteredContacts) { index, (contact, number) ->
                                val isFirst = index == 0
                                val isLast = index == filteredContacts.size - 1

                                Surface(
                                    modifier = Modifier.padding(horizontal = MainPageSideMargin),
                                    shape = when {
                                        roundness <= 0 -> androidx.compose.ui.graphics.RectangleShape
                                        isFirst && isLast -> RoundedCornerShape(roundness.dp)
                                        isFirst -> RoundedCornerShape(topStart = roundness.dp, topEnd = roundness.dp)
                                        isLast -> RoundedCornerShape(bottomStart = roundness.dp, bottomEnd = roundness.dp)
                                        else -> androidx.compose.ui.graphics.RectangleShape
                                    },
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(
                                        modifier = Modifier.padding(
                                            top = if (isFirst) 8.dp else 0.dp,
                                            bottom = if (isLast) 8.dp else 0.dp
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                val privacy = LocalPrivacyMask.current
                                                AukListItem(
                                                    headline = privacy.name(contact.name),
                                                    supporting = buildString {
                                                        contact.subtitle?.let { append("${privacy.text(it)} • ") }
                                                        number?.let { append(privacy.number(it).unbroken()) }
                                                    }.ifEmpty { null },
                                                    headlineMaxLines = 2,
                                                    supportingMaxLines = 2,
                                                    avatarName = contact.name,
                                                    photoUri = contact.photoUri,
                                                    onClick = {
                                                        contactPage.open(contact.id)
                                                    }
                                                )
                                            }
                                            number?.let { num ->
                                                IconButton(
                                                    onClick = { 
                                                        callLauncher.dial(num, contact)
                                                    },
                                                    modifier = Modifier.padding(end = 8.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Call,
                                                        stringResource(R.string.content_desc_call_named, LocalPrivacyMask.current.name(contact.name)),
                                                        tint = MaterialTheme.callButtonColors.icon
                                                    )
                                                }
                                            }
                                        }
                                        if (!isLast) {
                                            AukDivider(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            )
                                        }
                                    }
                                }
                            }
                            if (taggedNumbers.isNotEmpty()) item {
                                AukSectionHeader(title = stringResource(R.string.number_tag_search_header), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            }
                            itemsIndexed(taggedNumbers, key = { _, tag -> "tag:${tag.number}" }) { index, tag ->
                                val privacy = LocalPrivacyMask.current
                                AukExpressiveCardSegment(
                                    isFirst = index == 0,
                                    isLast = index == taggedNumbers.lastIndex,
                                    isCompact = true,
                                    modifier = Modifier.padding(horizontal = MainPageSideMargin)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            AukListItem(
                                                headline = privacy.number(tag.number),
                                                supportingContent = {
                                                    NumberTagText(
                                                        tag = tag.label,
                                                        style = AukListItemDefaults.supportingStyle(),
                                                        color = rememberTagTones(tag.color)?.text ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(top = 2.dp)
                                                    )
                                                },
                                                avatarName = privacy.number(tag.number),
                                                onClick = { contactPage.open("null", tag.number) }
                                            )
                                        }
                                        IconButton(onClick = { callLauncher.dial(tag.number, null) }) {
                                            Icon(Icons.Rounded.Call, stringResource(R.string.action_call), tint = MaterialTheme.callButtonColors.icon)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
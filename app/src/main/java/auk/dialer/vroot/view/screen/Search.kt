package auk.dialer.vroot.view.screen

import auk.dialer.vroot.view.components.LocalPrivacyMask
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberPermissionState
import auk.dialer.vroot.controller.util.subtitle
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.PreferenceManager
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
    animate: Boolean = true,
    content: @Composable () -> Unit
) {
    // The screen's own content stays built under the results, out of sight, touch and accessibility:
    // replaced by them, it was built again whole as the search closed, every tab of the main screen
    // in one frame.
    val transition = updateTransition(search.expanded, label = "HeaderSearchContent")
    val contentAlpha by transition.animateFloat(
        transitionSpec = { if (animate) spring(stiffness = Spring.StiffnessMediumLow) else snap() },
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
        transition.AnimatedVisibility(
            visible = { it },
            enter = if (animate) fadeIn() else EnterTransition.None,
            exit = if (animate) fadeOut() else ExitTransition.None
        ) {
            val permState = rememberPermissionState(Manifest.permission.READ_CONTACTS)
            ContactSearchResults(
                query = search.query,
                navigator = navigator,
                isGranted = permState.status == PermissionStatus.Granted,
                onRequestPermission = { permState.launchPermissionRequest() }
            )
        }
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
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val settingsState by prefs.settingsChanged.collectAsState()
    val roundness = remember(settingsState) { prefs.getInt(PreferenceManager.KEY_CARD_ROUNDNESS, 28) }
    val listState = rememberLazyListState()

    val filteredContacts = remember(query, contacts) {
        if (query.isBlank()) emptyList()
        else contacts.asSequence().filter { it.matches(query) }.map { it.contact }.take(50).toList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f)) {
            AnimatedContent(
                targetState = when {
                    isLoading && contacts.isEmpty() -> 0
                    query.isBlank() -> 1
                    filteredContacts.isEmpty() -> 2
                    else -> 3
                },
                transitionSpec = {
                    fadeIn() togetherWith fadeOut()
                },
                label = "SearchContentState"
            ) { state ->
                when (state) {
                    0 -> AukLoadingIndicatorView()
                    1 -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(roundness.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.size(120.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Search,
                                        null,
                                        modifier = Modifier.size(48.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                            Text(
                                stringResource(R.string.search_contacts_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                stringResource(R.string.search_type_to_start),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                    2 -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    stringResource(R.string.search_no_results_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    stringResource(R.string.search_no_results_hint),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    3 -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 100.dp)
                        ) {
                            item {
                                AukSectionHeader(title = stringResource(R.string.search_results_header), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            }

                            itemsIndexed(filteredContacts) { index, contact ->
                                val isFirst = index == 0
                                val isLast = index == filteredContacts.size - 1

                                Surface(
                                    modifier = Modifier.padding(horizontal = 16.dp),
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
                                                        contact.phoneNumbers.firstOrNull()?.let { append(privacy.number(it)) }
                                                    }.ifEmpty { null },
                                                    headlineMaxLines = 2,
                                                    supportingMaxLines = 2,
                                                    avatarName = contact.name,
                                                    photoUri = contact.photoUri,
                                                    onClick = {
                                                        focusManager.clearFocus()
                                                        keyboardController?.hide()
                                                        contactPage.open(contact.id)
                                                    }
                                                )
                                            }
                                            contact.phoneNumbers.firstOrNull()?.let { num ->
                                                IconButton(
                                                    onClick = { 
                                                        callLauncher.dial(num, contact)
                                                    },
                                                    modifier = Modifier.padding(end = 8.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Call,
                                                        null,
                                                        tint = MaterialTheme.colorScheme.primary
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
                        }
                    }
                }
            }
        }
    }
}

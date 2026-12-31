package auk.dialer.vroot.view.screen

import auk.dialer.vroot.view.components.MainPageSideMargin
import auk.dialer.vroot.view.components.mainPagePadding
import auk.dialer.vroot.view.components.mainPageButtons
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import auk.dialer.vroot.view.components.rememberVoicemailDiagnosticsCopy
import auk.dialer.vroot.view.components.LocalPrivacyMask
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Voicemail
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.view.components.rememberCurrentDay
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.VoicemailViewModel
import auk.dialer.vroot.controller.util.groupedByDay
import auk.dialer.vroot.controller.util.groupedByInitial
import auk.dialer.vroot.modal.data.VoicemailSort
import auk.dialer.vroot.view.components.SortChoiceSheet
import auk.dialer.vroot.view.components.SortOnlyFilterBar
import auk.dialer.vroot.view.components.rememberSortByLastName
import auk.dialer.vroot.view.components.rememberTabSort
import auk.dialer.vroot.view.components.voicemailSortChoices
import auk.dialer.vroot.controller.util.formatDuration
import auk.dialer.vroot.controller.util.formatTime
import auk.dialer.vroot.controller.util.getDefaultDialerIntent
import auk.dialer.vroot.controller.util.makeCall
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.modal.data.SimBadge
import auk.dialer.vroot.view.components.SimBadgeWithName
import auk.dialer.vroot.debug.VoicemailDebugMenu
import auk.dialer.vroot.modal.data.Voicemail
import auk.dialer.vroot.modal.data.VoicemailStatus
import auk.dialer.vroot.view.components.AudioMessageRow
import auk.dialer.vroot.view.components.AudioRowAction
import auk.dialer.vroot.view.components.AukExpressiveCardSegment
import auk.dialer.vroot.view.components.AukLoadingIndicatorView
import auk.dialer.vroot.view.components.AukSmallProgressIndicator
import auk.dialer.vroot.view.components.AukPullToRefreshIndicator
import auk.dialer.vroot.view.components.AukSectionHeader
import auk.dialer.vroot.view.components.PermissionDeniedView
import auk.dialer.vroot.view.components.AukConfirmationDialog
import auk.dialer.vroot.view.components.SelectionDeleteActionBar
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.components.navigationTabLabel
import auk.dialer.vroot.view.components.AukTextButton
import auk.dialer.vroot.controller.util.PreferenceManager
import org.koin.compose.koinInject
import auk.dialer.vroot.view.screen.transitions.NoTransitions
import auk.dialer.vroot.view.theme.aukExceptBottom
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.VoicemailScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.viewmodel.koinActivityViewModel

@Destination<RootGraph>(style = NoTransitions::class)
@Composable
fun VoicemailListScreen(navigator: DestinationsNavigator) {
    VoicemailScreenContent(navigator)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicemailScreenContent(
    navigator: DestinationsNavigator,
    showTopBar: Boolean = true,
    // False while another tab of the main screen is shown: the pager keeps this one composed.
    isShown: Boolean = true,
    // Hosted by the main screen, which shows the selection header in its own collapsing header.
    onSelectionStateChange: ((Boolean, (@Composable () -> Unit)?) -> Unit)? = null,
    onFilterBarChange: ((@Composable () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val viewModel: VoicemailViewModel = koinActivityViewModel()
    val sort = rememberTabSort(PreferenceManager.KEY_VOICEMAIL_SORT_ORDER, VoicemailSort.entries)
    val sortByLastName = rememberSortByLastName()
    LaunchedEffect(Unit) {
        onFilterBarChange?.invoke {
            val current = rememberTabSort(PreferenceManager.KEY_VOICEMAIL_SORT_ORDER, VoicemailSort.entries)
            val choices = voicemailSortChoices()
            SortOnlyFilterBar(choices.first { it.value == current.value }.label) { dismiss ->
                SortChoiceSheet(stringResource(R.string.voicemail_sort_title), choices, current.value, current.set, dismiss)
            }
        }
    }

    val voicemails by viewModel.voicemails.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    // Only the message playing reads its position: read here, every tick of it redrew every row.
    val playback = viewModel.playback.collectAsState()
    val playingId by remember { derivedStateOf { playback.value.playingId } }
    val playerIsPlaying by remember { derivedStateOf { playback.value.isPlaying } }
    val playingDurationMs by remember { derivedStateOf { playback.value.durationMs } }
    val playingPositionMs = remember(playback) { { playback.value.positionMs } }
    val message by viewModel.message.collectAsState()
    val audioUnavailable by viewModel.audioUnavailable.collectAsState()
    val isSpeakerOn by viewModel.isSpeakerOn.collectAsState()
    val downloadingId by viewModel.downloadingId.collectAsState()
    val status by viewModel.status.collectAsState()
    val syncFailed by viewModel.syncFailed.collectAsState()
    val syncFoundNothing by viewModel.syncFoundNothing.collectAsState()
    // The SIM each message came on, on a phone with more than one, as the settings name it.
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()
    // Asked of the telephony service, a call out of the process: not on the main thread.
    val sims by produceState(emptyMap(), settingsState) {
        value = withContext(Dispatchers.IO) { SimBadges.byAccountId(context, prefs) }
    }
    val showSimName = remember(settingsState) { prefs.getBoolean(PreferenceManager.KEY_SIM_SHOW_NAME, false) }

    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    val isSelecting = selectedIds.isNotEmpty()
    // A message deleted or gone from the mailbox leaves the selection.
    LaunchedEffect(voicemails) {
        val present = voicemails.map { it.id }.toSet()
        selectedIds = selectedIds.filter { it in present }.toSet()
    }
    BackHandler(enabled = isSelecting) { selectedIds = emptySet() }
    val selectionActionBar: @Composable () -> Unit = {
        SelectionDeleteActionBar(
            selectedCount = selectedIds.size,
            onClearSelection = { selectedIds = emptySet() },
            confirmTitle = pluralStringResource(R.plurals.voicemail_delete_selected_title, selectedIds.size, selectedIds.size),
            confirmMessage = pluralStringResource(R.plurals.voicemail_delete_selected_message, selectedIds.size),
            onDelete = {
                viewModel.delete(selectedIds)
                selectedIds = emptySet()
            }
        )
    }
    LaunchedEffect(isSelecting, selectedIds.size) {
        onSelectionStateChange?.invoke(isSelecting, if (isSelecting) selectionActionBar else null)
    }

    // One message deleted from its menu is asked about like several are.
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }
    pendingDeleteId?.let { id ->
        AukConfirmationDialog(
            onDismissRequest = { pendingDeleteId = null },
            onConfirm = {
                viewModel.delete(setOf(id))
                pendingDeleteId = null
            },
            title = pluralStringResource(R.plurals.voicemail_delete_selected_title, 1, 1),
            message = pluralStringResource(R.plurals.voicemail_delete_selected_message, 1),
            confirmLabel = stringResource(R.string.action_delete),
            icon = Icons.Outlined.Delete,
            isDestructive = true
        )
    }

    var isDefaultDialer by remember { mutableStateOf(viewModel.isDefaultDialer()) }
    val snackbarHostState = remember { SnackbarHostState() }
    val audioUnavailableText = stringResource(R.string.voicemail_audio_unavailable)

    // The list itself is read on ON_RESUME below, which the observer receives as soon as it is added.
    LaunchedEffect(Unit) {
        if (isDefaultDialer) viewModel.registerSmsFilter()
    }

    // Re-read on every return to the screen. The provider does notify us of new
    // rows, but the system freezes backgrounded apps, so a message imported
    // while the phone was locked can land without that notice ever arriving,
    // leaving a stale list in front of someone who just tapped the notification.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    // Playback stops with the list out of sight (other tab, other screen, app in the background):
    // nothing else on screen could stop it.
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    isDefaultDialer = viewModel.isDefaultDialer()
                    if (isDefaultDialer) viewModel.fetchVoicemails()
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> viewModel.stopPlayback()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopPlayback()
        }
    }
    LaunchedEffect(isShown) {
        if (!isShown) viewModel.stopPlayback()
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(audioUnavailable) {
        if (audioUnavailable) {
            snackbarHostState.showSnackbar(audioUnavailableText)
            viewModel.consumeAudioUnavailable()
        }
    }

    val syncFailedText = stringResource(voicemailStatusTitle(status))
    LaunchedEffect(syncFailed) {
        if (syncFailed) {
            snackbarHostState.showSnackbar(syncFailedText)
            viewModel.consumeSyncFailed()
        }
    }

    val syncFoundNothingText = stringResource(R.string.voicemail_sync_no_new)
    LaunchedEffect(syncFoundNothing) {
        if (syncFoundNothing) {
            snackbarHostState.showSnackbar(syncFoundNothingText)
            viewModel.consumeSyncFoundNothing()
        }
    }

    val headerSearch = rememberHeaderSearchState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (showTopBar) {
                if (isSelecting) {
                    selectionActionBar()
                } else {
                    TopBar(navigator, navigationTabLabel(PreferenceManager.TAB_VOICEMAIL), headerSearch)
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Debug builds only: the release source set makes this an empty function.
        floatingActionButton = {
            Box(modifier = Modifier.mainPageButtons()) {
                VoicemailDebugMenu(onChanged = { viewModel.fetchVoicemails() })
            }
        },
        // Inside the main screen, its bottom bar already clears the navigation bar.
        contentWindowInsets = if (showTopBar) {
            WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
        } else {
            WindowInsets(0)
        }
    ) { padding ->
        HeaderSearchContent(headerSearch, navigator, Modifier.padding(padding.aukExceptBottom()).fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    !isDefaultDialer -> PermissionDeniedView(
                        icon = Icons.Outlined.Voicemail,
                        title = stringResource(R.string.voicemail_needs_default_dialer_title),
                        description = stringResource(R.string.voicemail_needs_default_dialer_description),
                        buttonText = stringResource(R.string.default_dialer_set_as_default),
                        onGrantClick = { context.startActivity(getDefaultDialerIntent(context)) }
                    )

                    isLoading -> AukLoadingIndicatorView(modifier = Modifier.fillMaxSize())

                    else -> {
                        val pullToRefreshState = rememberPullToRefreshState()
                        PullToRefreshBox(
                            isRefreshing = isSyncing,
                            onRefresh = { viewModel.syncNow() },
                            modifier = Modifier.fillMaxSize(),
                            state = pullToRefreshState,
                            indicator = {
                                AukPullToRefreshIndicator(state = pullToRefreshState, isRefreshing = isSyncing)
                            }
                        ) {
                            if (voicemails.isEmpty()) {
                                VoicemailStatusState(
                                    status = status,
                                    onOpenSettings = { navigator.navigate(VoicemailScreenDestination) }
                                )
                            } else {
                                val today = rememberCurrentDay()
                                val heard = stringResource(R.string.sort_header_heard)
                                val unread = stringResource(R.string.sort_header_unread)
                                val groupedVoicemails = remember(voicemails, today, sort.value, sortByLastName, heard, unread) {
                                    when (sort.value) {
                                        VoicemailSort.Newest -> voicemails.sortedByDescending { it.date }.groupedByDay(context) { it.date }
                                        VoicemailSort.Oldest -> voicemails.sortedBy { it.date }.groupedByDay(context) { it.date }
                                        VoicemailSort.Unread -> voicemails.sortedByDescending { it.date }.groupBy { it.isRead }
                                            .toSortedMap()
                                            .mapKeys { (isRead, _) -> if (isRead) heard else unread }
                                        VoicemailSort.Name -> voicemails.groupedByInitial(
                                            sortByLastName,
                                            { it.contactName?.trim()?.takeIf { name -> name.isNotEmpty() } },
                                            { it.number.orEmpty() }
                                        )
                                    }
                                }
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = mainPagePadding(top = 8.dp, bottom = 16.dp + padding.calculateBottomPadding())
                                ) {
                                    groupedVoicemails.forEach { (header, group) ->
                                        item(key = "header:$header", contentType = "header") {
                                            AukSectionHeader(title = header)
                                        }
                                        itemsIndexed(
                                            group,
                                            key = { _, voicemail -> voicemail.id },
                                            contentType = { _, _ -> "voicemail" }
                                        ) { index, voicemail ->
                                            val isLast = index == group.lastIndex
                                            AukExpressiveCardSegment(
                                                isFirst = index == 0,
                                                isLast = isLast,
                                                isCompact = true,
                                                selected = voicemail.id in selectedIds,
                                                modifier = Modifier
                                                    .padding(horizontal = MainPageSideMargin)
                                                    .padding(bottom = if (isLast) 8.dp else 0.dp)
                                            ) {
                                                VoicemailRow(
                                                    voicemail = voicemail,
                                                    sim = voicemail.phoneAccountId?.let { sims[it] },
                                                    showSimName = showSimName,
                                                    isDownloading = downloadingId == voicemail.id,
                                                    isCurrent = playingId == voicemail.id,
                                                    isPlaying = playerIsPlaying && playingId == voicemail.id,
                                                    positionMs = playingPositionMs,
                                                    durationMs = playingDurationMs,
                                                    isSpeakerOn = isSpeakerOn,
                                                    onToggle = { viewModel.togglePlayback(voicemail) },
                                                    onSeek = { viewModel.seekTo(it) },
                                                    onToggleSpeaker = { viewModel.toggleSpeaker() },
                                                    onToggleRead = {
                                                        viewModel.markAsRead(voicemail.id, !voicemail.isRead)
                                                    },
                                                    onDelete = { pendingDeleteId = voicemail.id },
                                                    selected = voicemail.id in selectedIds,
                                                    selectionMode = isSelecting,
                                                    onToggleSelection = {
                                                        selectedIds = if (voicemail.id in selectedIds) {
                                                            selectedIds - voicemail.id
                                                        } else {
                                                            selectedIds + voicemail.id
                                                        }
                                                    }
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
}

@Composable
private fun VoicemailRow(
    voicemail: Voicemail,
    sim: SimBadge?,
    showSimName: Boolean,
    isDownloading: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    positionMs: () -> Int,
    durationMs: Int,
    isSpeakerOn: Boolean,
    onToggle: () -> Unit,
    onSeek: (Int) -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    selected: Boolean,
    selectionMode: Boolean,
    onToggleSelection: () -> Unit
) {
    val context = LocalContext.current
    val privacy = LocalPrivacyMask.current
    val displayName = voicemail.contactName?.let { privacy.name(it) }
        ?: voicemail.number?.takeIf { it.isNotBlank() }?.let { privacy.number(it) }
        ?: stringResource(R.string.label_unknown)

    key(voicemail.id) {
        AudioMessageRow(
            title = displayName,
            subtitle = buildRowSubtitle(context, voicemail),
            avatarName = displayName,
            photoUri = voicemail.photoUri,
            avatarIcon = if (voicemail.contactName == null) Icons.Outlined.Voicemail else null,
            emphasized = !voicemail.isRead,
            // Another app's message without its audio yet can be asked to download it.
            canPlay = voicemail.hasContent || !voicemail.isOwnedBy(context.packageName),
            isLoading = isDownloading,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            isSpeakerOn = isSpeakerOn,
            onToggle = onToggle,
            onSeek = onSeek,
            onToggleSpeaker = onToggleSpeaker,
            actions = listOfNotNull(
                // A hidden caller leaves no number to call back.
                voicemail.number?.takeIf { it.isNotBlank() }?.let { number ->
                    AudioRowAction(
                        label = stringResource(R.string.notif_action_call_back),
                        icon = Icons.Outlined.Call,
                        onClick = { makeCall(context, number) }
                    )
                },
                AudioRowAction(
                    label = stringResource(
                        if (voicemail.isRead) R.string.voicemail_mark_unread else R.string.voicemail_mark_read
                    ),
                    icon = if (voicemail.isRead) Icons.Outlined.MarkEmailUnread else Icons.Outlined.MarkEmailRead,
                    onClick = onToggleRead
                ),
                AudioRowAction(
                    label = stringResource(R.string.action_delete),
                    icon = Icons.Outlined.Delete,
                    onClick = onDelete
                )
            ),
            subtitleEnd = sim?.let {
                {
                    SimBadgeWithName(
                        sim = it,
                        showName = showSimName,
                        textStyle = MaterialTheme.typography.bodySmall,
                        textColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            selected = selected,
            selectionMode = selectionMode,
            onToggleSelection = onToggleSelection
        )
    }
}

/**
 * When, and how long: the day is left out, as the group this row sits in already carries it. The
 * SIM the message came on follows as a badge.
 */
private fun buildRowSubtitle(
    context: android.content.Context,
    voicemail: Voicemail
): String = buildString {
    append(formatTime(context, voicemail.date))
    if (voicemail.durationSeconds > 0) {
        append("  ·  ")
        append(formatDuration(voicemail.durationSeconds.toLong()))
    }
}

/**
 * Fills the empty list with what is actually going on. An empty mailbox and a
 * carrier that never answered look identical otherwise, and only one of them is
 * something the user can act on.
 */
@Composable
private fun VoicemailStatusState(
    status: VoicemailStatus,
    onOpenSettings: () -> Unit
) {
    val title = stringResource(voicemailStatusTitle(status))
    val description = stringResource(statusDescription(status))
    val offersSettings = status == VoicemailStatus.NotProvisioned ||
        status == VoicemailStatus.AuthenticationRejected
    // Every state but a pending activation is a problem worth reporting, with what it takes to fix it.
    val offersDiagnostics = status != VoicemailStatus.ActivationPending
    val diagnostics = rememberVoicemailDiagnosticsCopy()

    Column(
        // Scrolls so that it can be pulled down to read the mailbox again, and read in full with large text.
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(28.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Voicemail,
                contentDescription = null,
                modifier = Modifier.size(60.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)
        )
        if (offersSettings) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onOpenSettings) {
                Text(stringResource(R.string.voicemail_status_open_settings))
            }
        }
        if (offersDiagnostics) {
            Spacer(modifier = Modifier.height(8.dp))
            AukTextButton(onClick = diagnostics.copy, enabled = !diagnostics.inProgress) {
                if (diagnostics.inProgress) {
                    AukSmallProgressIndicator()
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(R.string.voicemail_copy_diagnostics))
            }
        }
    }
}

/** The short name of what [status] means for the mailbox. */
internal fun voicemailStatusTitle(status: VoicemailStatus): Int = when (status) {
    VoicemailStatus.CarrierUnsupported -> R.string.voicemail_status_unsupported_title
    VoicemailStatus.CarrierSettingsMissing -> R.string.voicemail_status_no_settings_title
    VoicemailStatus.NotProvisioned -> R.string.voicemail_status_not_provisioned_title
    VoicemailStatus.ActivationPending -> R.string.voicemail_status_activation_title
    VoicemailStatus.ServiceRefused -> R.string.voicemail_status_refused_title
    VoicemailStatus.AuthenticationRejected -> R.string.voicemail_status_auth_title
    VoicemailStatus.ServerUnreachable -> R.string.voicemail_status_unreachable_title
    // NotDefaultDialer never reaches here: the screen shows its own prompt.
    VoicemailStatus.Ready, VoicemailStatus.NotDefaultDialer -> R.string.voicemail_empty_title
}

private fun statusDescription(status: VoicemailStatus): Int = when (status) {
    VoicemailStatus.CarrierUnsupported -> R.string.voicemail_status_unsupported_description
    VoicemailStatus.CarrierSettingsMissing -> R.string.voicemail_status_no_settings_description
    VoicemailStatus.NotProvisioned -> R.string.voicemail_status_not_provisioned_description
    VoicemailStatus.ActivationPending -> R.string.voicemail_status_activation_description
    VoicemailStatus.ServiceRefused -> R.string.voicemail_status_refused_description
    VoicemailStatus.AuthenticationRejected -> R.string.voicemail_status_auth_description
    VoicemailStatus.ServerUnreachable -> R.string.voicemail_status_unreachable_description
    VoicemailStatus.Ready, VoicemailStatus.NotDefaultDialer -> R.string.voicemail_empty_description
}

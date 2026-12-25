package auk.dialer.vroot.view.screen.settings

import androidx.compose.runtime.LaunchedEffect
import android.app.Activity
import auk.dialer.vroot.view.components.MainPageSideMargin
import auk.dialer.vroot.view.components.mainPagePadding
import auk.dialer.vroot.view.components.LocalPrivacyMask
import auk.dialer.vroot.view.components.AukScaffold
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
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
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.CallRecorder
import auk.dialer.vroot.controller.CallRecordingsViewModel
import auk.dialer.vroot.controller.RecordingEntry
import auk.dialer.vroot.controller.RecordingStorage
import auk.dialer.vroot.controller.util.SpeechPlayer
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.groupedByDay
import auk.dialer.vroot.controller.util.groupedByInitial
import auk.dialer.vroot.modal.data.RecordingSort
import auk.dialer.vroot.view.components.SortChoiceSheet
import auk.dialer.vroot.view.components.SortOnlyFilterBar
import auk.dialer.vroot.view.components.recordingSortChoices
import auk.dialer.vroot.view.components.rememberSortByLastName
import auk.dialer.vroot.view.components.rememberTabSort
import auk.dialer.vroot.controller.util.formatDuration
import auk.dialer.vroot.controller.util.formatTime
import auk.dialer.vroot.view.components.AudioMessageRow
import auk.dialer.vroot.view.components.AudioRowAction
import auk.dialer.vroot.view.components.AukConfirmationDialog
import auk.dialer.vroot.view.components.AukExpressiveCardSegment
import auk.dialer.vroot.view.components.AukLoadingIndicatorView
import auk.dialer.vroot.view.components.AukSectionHeader
import auk.dialer.vroot.view.components.SelectionDeleteActionBar
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import org.koin.compose.viewmodel.koinActivityViewModel

@Destination<RootGraph>
@Composable
fun CallRecordingsScreen(
    navigator: DestinationsNavigator
) {
    CallRecordingsContent(onNavigateUp = { navigator.navigateUp() })
}

/**
 * The saved call recordings, laid out and played like voicemails. With [onNavigateUp] it is a
 * screen of its own with a back arrow, without it a tab of the main screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallRecordingsContent(
    onNavigateUp: (() -> Unit)? = null,
    // False while another tab of the main screen is shown: the pager keeps this one composed.
    isShown: Boolean = true,
    // Hosted by the main screen, which shows the selection header in its own collapsing header.
    onSelectionStateChange: ((Boolean, (@Composable () -> Unit)?) -> Unit)? = null,
    onFilterBarChange: ((@Composable () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val viewModel: CallRecordingsViewModel = koinActivityViewModel()
    val sort = rememberTabSort(PreferenceManager.KEY_RECORDINGS_SORT_ORDER, RecordingSort.entries)
    val sortByLastName = rememberSortByLastName()
    LaunchedEffect(Unit) {
        onFilterBarChange?.invoke {
            val current = rememberTabSort(PreferenceManager.KEY_RECORDINGS_SORT_ORDER, RecordingSort.entries)
            val choices = recordingSortChoices()
            SortOnlyFilterBar(choices.first { it.value == current.value }.label) { dismiss ->
                SortChoiceSheet(stringResource(R.string.recordings_sort_title), choices, current.value, current.set, dismiss)
            }
        }
    }
    val recordings by viewModel.recordings.collectAsState()
    var pendingDelete by remember { mutableStateOf<CallRecorder.Recording?>(null) }
    val shareTitle = stringResource(R.string.call_recordings_share)
    // A recording an earlier install left in the shared folder is not this app's to delete:
    // Android asks the user first.
    var refused by remember { mutableStateOf(emptyList<CallRecorder.Recording>()) }
    var consentGiven by remember { mutableIntStateOf(0) }
    val deleteConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (RecordingStorage.deletesOnceAllowed && result.resultCode == Activity.RESULT_OK) consentGiven++ else viewModel.refresh()
    }
    fun delete(selection: List<CallRecorder.Recording>) {
        refused = selection.filterNot { CallRecorder.delete(context, it) }
        RecordingStorage.deleteRequest(context, refused.map { it.stored })?.let {
            deleteConsent.launch(IntentSenderRequest.Builder(it).build())
        }
        viewModel.refresh()
    }
    LaunchedEffect(consentGiven) { if (consentGiven > 0) delete(refused) }
    val earlierRecordingsAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refresh()
    }

    // Same player as voicemails: loudspeaker or earpiece, with the screen off against the ear.
    var playingPath by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    // Read by the row playing alone, through a lambda: read by the list, every tick redrew every row.
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    var isSpeakerOn by remember { mutableStateOf(true) }
    val playbackFailedText = stringResource(R.string.call_recordings_playback_failed)
    val player = remember {
        SpeechPlayer<String>(
            context = context.applicationContext,
            onUpdate = { path, playing, position, duration ->
                playingPath = path
                isPlaying = playing
                positionMs = position
                durationMs = duration
            },
            onError = { Toast.makeText(context, playbackFailedText, Toast.LENGTH_SHORT).show() },
            onAudioUnavailable = { Toast.makeText(context, playbackFailedText, Toast.LENGTH_SHORT).show() },
        )
    }

    // Playback stops with the list out of sight, and the list is read again on each return, a
    // call having possibly been recorded meanwhile.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> viewModel.refresh()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.release()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }
    LaunchedEffect(isShown) {
        if (!isShown) player.release()
    }

    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    val isSelecting = selectedPaths.isNotEmpty()
    // A recording deleted or gone from the folder leaves the selection.
    LaunchedEffect(recordings) {
        val present = recordings.orEmpty().map { it.recording.key }.toSet()
        selectedPaths = selectedPaths.filter { it in present }.toSet()
    }
    BackHandler(enabled = isSelecting) { selectedPaths = emptySet() }
    val selectionActionBar: @Composable () -> Unit = {
        SelectionDeleteActionBar(
            selectedCount = selectedPaths.size,
            onClearSelection = { selectedPaths = emptySet() },
            confirmTitle = pluralStringResource(R.plurals.call_recordings_delete_selected_title, selectedPaths.size, selectedPaths.size),
            confirmMessage = pluralStringResource(R.plurals.call_recordings_delete_selected_message, selectedPaths.size),
            onDelete = {
                if (playingPath in selectedPaths) player.release()
                delete(recordings.orEmpty().filter { it.recording.key in selectedPaths }.map { it.recording })
                selectedPaths = emptySet()
            }
        )
    }
    LaunchedEffect(isSelecting, selectedPaths.size) {
        onSelectionStateChange?.invoke(isSelecting, if (isSelecting) selectionActionBar else null)
    }

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.Recording),
        topBar = {
            if (onNavigateUp != null && isSelecting) {
                selectionActionBar()
            } else if (onNavigateUp != null) {
                TopAppBar(
                    colors = aukAccentTopAppBarColors(),
                    title = { AukTopBarTitle(stringResource(R.string.call_recordings_title)) },
                    navigationIcon = {
                        IconButton(onClick = onNavigateUp) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    }
                )
            }
        },
        // As a tab, the main screen's header and bottom bar already clear the system bars, and its
        // header is the one that collapses.
        contentWindowInsets = if (onNavigateUp != null) ScaffoldDefaults.contentWindowInsets else WindowInsets(0),
        collapsing = onNavigateUp != null,
        glassHeaderMargin = MainPageSideMargin
    ) { padding ->
        Box(modifier = Modifier.padding(padding.aukExceptBottom()).fillMaxSize()) {
            val list = recordings
            when {
                list == null -> AukLoadingIndicatorView(modifier = Modifier.fillMaxSize())
                list.isEmpty() -> EmptyRecordingsState(
                    // After a reinstall, the recordings kept in the shared folder only show once allowed.
                    onFindEarlier = if (RecordingStorage.canReadSharedRecordings(context)) null else {
                        { earlierRecordingsAccess.launch(RecordingStorage.sharedReadPermission) }
                    }
                )
                else -> {
                    val listState = rememberLazyListState()
                    // A recording made meanwhile can open a new day above the list, which would keep
                    // its place on the day it showed first and leave the new one out of sight: a list
                    // read from its top stays at its top. Worked out before the new list is laid out.
                    val wasAtTop = remember(list) {
                        listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                    }
                    LaunchedEffect(list) { if (wasAtTop) listState.scrollToItem(0) }
                    val today = rememberCurrentDay()
                    val grouped = remember(list, today, sort.value, sortByLastName) {
                        when (sort.value) {
                            RecordingSort.Newest -> list.sortedByDescending { it.recording.startedAt }.groupedByDay(context) { it.recording.startedAt }
                            RecordingSort.Oldest -> list.sortedBy { it.recording.startedAt }.groupedByDay(context) { it.recording.startedAt }
                            // One list under no header: the order is the point, not a day or a letter.
                            RecordingSort.Longest -> mapOf("" to list.sortedByDescending { it.recording.durationMs })
                            RecordingSort.Name -> list.groupedByInitial(
                                sortByLastName,
                                { it.name.takeIf { name -> name.any(Char::isLetter) } },
                                { it.name }
                            )
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = mainPagePadding(top = 8.dp, bottom = 16.dp + padding.calculateBottomPadding())
                    ) {
                        grouped.forEach { (header, group) ->
                            if (header.isNotEmpty()) {
                                item(key = "header:$header", contentType = "header") {
                                    AukSectionHeader(title = header)
                                }
                            }
                            itemsIndexed(
                                group,
                                key = { _, entry -> entry.recording.key },
                                contentType = { _, _ -> "recording" }
                            ) { index, entry ->
                                val isLast = index == group.lastIndex
                                val recording = entry.recording
                                val path = recording.key
                                val isCurrent = playingPath == path
                                AukExpressiveCardSegment(
                                    isFirst = index == 0,
                                    isLast = isLast,
                                    isCompact = true,
                                    selected = path in selectedPaths,
                                    modifier = Modifier
                                        .padding(horizontal = MainPageSideMargin)
                                        .padding(bottom = if (isLast) 8.dp else 0.dp)
                                ) {
                                    RecordingRow(
                                        entry = entry,
                                        isCurrent = isCurrent,
                                        isPlaying = isCurrent && isPlaying,
                                        positionMs = { positionMs },
                                        durationMs = durationMs,
                                        isSpeakerOn = isSpeakerOn,
                                        onToggle = { player.toggle(path, recording.stored.uri) },
                                        onSeek = { player.seekTo(it) },
                                        onToggleSpeaker = {
                                            isSpeakerOn = !isSpeakerOn
                                            player.setSpeakerOn(isSpeakerOn)
                                        },
                                        onShare = { CallRecorder.share(context, recording, shareTitle) },
                                        onDelete = {
                                            if (isCurrent) player.release()
                                            pendingDelete = recording
                                        },
                                        selected = path in selectedPaths,
                                        selectionMode = isSelecting,
                                        onToggleSelection = {
                                            selectedPaths = if (path in selectedPaths) selectedPaths - path else selectedPaths + path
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

    pendingDelete?.let { recording ->
        AukConfirmationDialog(
            onDismissRequest = { pendingDelete = null },
            onConfirm = {
                delete(listOf(recording))
                pendingDelete = null
            },
            title = stringResource(R.string.call_recordings_delete_title),
            message = stringResource(R.string.call_recordings_delete_message),
            confirmLabel = stringResource(R.string.action_delete),
            icon = Icons.Default.Delete,
            isDestructive = true
        )
    }
}

@Composable
private fun RecordingRow(
    entry: RecordingEntry,
    isCurrent: Boolean,
    isPlaying: Boolean,
    positionMs: () -> Int,
    durationMs: Int,
    isSpeakerOn: Boolean,
    onToggle: () -> Unit,
    onSeek: (Int) -> Unit,
    onToggleSpeaker: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    selected: Boolean,
    selectionMode: Boolean,
    onToggleSelection: () -> Unit
) {
    val context = LocalContext.current
    val recording = entry.recording
    val privacy = LocalPrivacyMask.current
    // An unknown caller goes by their number, which the mask then treats as one.
    val shownName = privacy.name(entry.name)

    key(recording.key) {
        AudioMessageRow(
            title = shownName,
            subtitle = recordingSubtitle(context, recording),
            avatarName = shownName,
            photoUri = entry.photoUri,
            avatarIcon = if (entry.isIdentified) null else Icons.Outlined.MicNone,
            emphasized = false,
            canPlay = true,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            isSpeakerOn = isSpeakerOn,
            onToggle = onToggle,
            onSeek = onSeek,
            onToggleSpeaker = onToggleSpeaker,
            actions = listOf(
                AudioRowAction(stringResource(R.string.call_recordings_share), Icons.Outlined.Share, onShare),
                AudioRowAction(stringResource(R.string.action_delete), Icons.Outlined.Delete, onDelete)
            ),
            selected = selected,
            selectionMode = selectionMode,
            onToggleSelection = onToggleSelection
        )
    }
}

/** Time, then length, like a voicemail's details: the day is the group the row sits in. */
private fun recordingSubtitle(context: Context, recording: CallRecorder.Recording): String = buildString {
    append(formatTime(context, recording.startedAt))
    if (recording.durationMs > 0) {
        append("  ·  ")
        append(formatDuration(recording.durationMs / 1000))
    }
}

@Composable
private fun EmptyRecordingsState(onFindEarlier: (() -> Unit)?) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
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
                imageVector = Icons.Outlined.MicNone,
                contentDescription = null,
                modifier = Modifier.size(60.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.call_recordings_empty),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.call_recordings_empty_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)
        )
        if (onFindEarlier != null) {
            Text(
                text = stringResource(R.string.settings_call_recording_previous_supporting),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)
            )
            FilledTonalButton(onClick = onFindEarlier) {
                Text(stringResource(R.string.settings_call_recording_previous))
            }
        }
    }
}

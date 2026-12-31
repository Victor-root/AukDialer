package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.view.components.AukDialogAction
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.controller.callbubble.CallBubble
import androidx.lifecycle.compose.LifecycleResumeEffect
import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.Settings
import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.components.AukScaffold
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.view.components.AukSelectionDialog
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSectionHeader
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.components.ScrollToTopButton
import auk.dialer.vroot.view.components.scrollBackToTop
import auk.dialer.vroot.view.components.rememberCallCapablePhoneAccounts
import auk.dialer.vroot.view.components.rememberSimDetails
import auk.dialer.vroot.view.components.rememberSimLabels
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage
import auk.dialer.vroot.controller.util.CallBackgroundStore
import android.content.Intent
import android.telecom.TelecomManager
import androidx.compose.material.icons.automirrored.outlined.PhoneCallback
import androidx.compose.material.icons.automirrored.outlined.VolumeUp

import auk.dialer.vroot.controller.util.makeCall
import com.ramcosta.composedestinations.generated.destinations.SpeedDialScreenDestination
import com.ramcosta.composedestinations.generated.destinations.CallButtonsScreenDestination
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.TheaterComedy
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun CallAccountsScreen(
    navigator: DestinationsNavigator
) {
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    val listState = rememberSettingsListState(SettingsPage.Calls)
    val scope = rememberCoroutineScope()
    val showButton by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0
        }
    }
    
    val settingsState by prefs.settingsChanged.collectAsState()
    var speedDial by remember(settingsState) { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SPEED_DIAL, true)) }
    var t9Dialing by remember(settingsState) { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_T9_DIALING, true)) }
    var proximitySensor by remember(settingsState) { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_PROXIMITY_SENSOR, true)) }
    var autoSpeaker by remember(settingsState) { mutableStateOf(prefs.autoSpeaker) }
    var callBackgroundPhoto by remember(settingsState) { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_CALL_BACKGROUND_CONTACT_PHOTO, true)) }
    var callBackgroundStyle by remember(settingsState) {
        mutableStateOf(prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, PreferenceManager.CALL_BACKGROUND_ANIMATED))
    }
    var answerWithVolumeUp by remember(settingsState) { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_ANSWER_WITH_VOLUME_UP, false)) }
    var incomingCallUI by remember(settingsState) { mutableStateOf(prefs.getInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, 0)) }
    var autoRedial by remember(settingsState) { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_AUTO_REDIAL_BUSY, false)) }
    var redialAttempts by remember(settingsState) { mutableStateOf(prefs.getInt(PreferenceManager.KEY_REDIAL_ATTEMPTS, 3)) }
    var redialDelay by remember(settingsState) { mutableStateOf(prefs.getInt(PreferenceManager.KEY_REDIAL_DELAY, 3000)) }
    var defaultSim by remember(settingsState) { mutableStateOf(prefs.getInt("default_sim", 0)) }
    // Only the SIMs really in the phone, and no choice at all with a single one.
    val simAccounts = rememberCallCapablePhoneAccounts()
    val simLabels = rememberSimLabels(simAccounts)
    val askEveryTimeLabel = stringResource(R.string.sim_ask_every_time)
    val simCards = remember(settingsState) { SimBadges.all(context, prefs) }
    val showSimName = remember(settingsState) { prefs.getBoolean(PreferenceManager.KEY_SIM_SHOW_NAME, false) }

    var defaultCallBg by remember(settingsState) { mutableStateOf(CallBackgroundStore.defaultModel(context)) }
    var savingCallBg by remember { mutableStateOf(false) }
    val defaultCallBgLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.noted { "SIMs" }
            scope.launch {
                savingCallBg = true
                val ok = CallBackgroundStore.saveDefault(context, uri)
                savingCallBg = false
                if (ok) defaultCallBg = CallBackgroundStore.defaultModelAsync(context)
            }
        }
    }

    var showSimDialog by rememberSaveable { mutableStateOf(false) }
    var showCallWaitingDialog by rememberSaveable { mutableStateOf(false) }
    var showCallBackgroundPicker by rememberSaveable { mutableStateOf(false) }

    val callBubble = koinInject<CallBubble>()
    var callBubbleOn by remember(settingsState) { mutableStateOf(callBubble.isOn()) }
    var showBubblePermission by rememberSaveable { mutableStateOf(false) }
    // Off to Android's settings for the bubble: turned on by coming back with the permission.
    var awaitingBubblePermission by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (awaitingBubblePermission && Settings.canDrawOverlays(context)) {
            prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE, true)
        }
        awaitingBubblePermission = false
        callBubbleOn = callBubble.isOn()
        onPauseOrDispose { }
    }

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.Calls),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_call_title)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        floatingActionButton = {
            ScrollToTopButton(
                visible = showButton,
                onClick = {
                    scope.launch {
                        listState.scrollBackToTop()
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_call_speed_dial),
                        supporting = if (speedDial) stringResource(R.string.settings_call_enabled) else stringResource(R.string.settings_call_disabled),
                        leadingIcon = Icons.Outlined.Speed,
                        onClick = { navigator.navigate(SpeedDialScreenDestination) }
                    )
                    if (simAccounts.size > 1) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        AukListItem(
                            headline = stringResource(R.string.settings_call_default_sim),
                            supporting = simLabels.getOrNull(defaultSim - 1) ?: askEveryTimeLabel,
                            leadingIcon = Icons.Outlined.SimCard,
                            onClick = { showSimDialog = true }
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AukListItem(
                        headline = stringResource(R.string.settings_call_calling_accounts),
                        supporting = stringResource(R.string.settings_call_calling_accounts_supporting),
                        leadingIcon = Icons.Outlined.Settings,
                        onClick = {
                            try {
                                val intent = Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Journal.failed(e) { "SIMs" }
                                try {
                                    val intent = Intent("android.telecom.action.SHOW_CALL_SETTINGS").apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(intent)
                                } catch (e2: Exception) {
                                    Journal.failed(e2) { "SIMs" }
                                    try {
                                        val intent = Intent(android.provider.Settings.ACTION_SETTINGS).apply {
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        context.startActivity(intent)
                                    } catch (e3: Exception) {
                                        Journal.failed(e3) { "SIMs" }
                                    }
                                }
                            }
                        }
                    )
                }
            }

            if (simCards.isNotEmpty()) {
                item {
                    SimCardsSettings(simCards, prefs, showSimName)
                }
            }

            item {
                AukExpressiveCard {
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_call_t9_dialing),
                        supporting = stringResource(R.string.settings_call_t9_dialing_supporting),
                        leadingIcon = Icons.Outlined.Dialpad,
                        checked = t9Dialing,
                        onCheckedChange = {
                            t9Dialing = it
                            prefs.setBoolean(PreferenceManager.KEY_T9_DIALING, it)
                        }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_call_proximity_sensor),
                        supporting = stringResource(R.string.settings_call_proximity_sensor_supporting),
                        leadingIcon = Icons.Outlined.Sensors,
                        checked = proximitySensor,
                        onCheckedChange = {
                            proximitySensor = it
                            prefs.setBoolean(PreferenceManager.KEY_PROXIMITY_SENSOR, it)
                        }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val autoSpeakerOptions = listOf(
                        stringResource(R.string.settings_call_disabled) to PreferenceManager.AUTO_SPEAKER_OFF,
                        stringResource(R.string.settings_call_auto_speaker_once_on) to PreferenceManager.AUTO_SPEAKER_ONCE_ON,
                        stringResource(R.string.settings_call_auto_speaker_from_start) to PreferenceManager.AUTO_SPEAKER_FROM_START,
                        stringResource(R.string.settings_call_auto_speaker_at_start_only) to PreferenceManager.AUTO_SPEAKER_AT_START_ONLY
                    )
                    val autoSpeakerDescriptions = listOf(
                        stringResource(R.string.settings_call_auto_speaker_off_supporting),
                        stringResource(R.string.settings_call_auto_speaker_once_on_supporting),
                        stringResource(R.string.settings_call_auto_speaker_from_start_supporting),
                        stringResource(R.string.settings_call_auto_speaker_at_start_only_supporting)
                    )
                    AukSelectListItem(
                        headline = stringResource(R.string.settings_call_auto_speaker),
                        supporting = autoSpeakerOptions.first { it.second == autoSpeaker }.first,
                        leadingIcon = Icons.AutoMirrored.Outlined.VolumeUp,
                        options = autoSpeakerOptions,
                        selectedValue = autoSpeaker,
                        onValueChange = {
                            autoSpeaker = it
                            prefs.autoSpeaker = it
                        },
                        optionSupporting = { autoSpeakerDescriptions[it] }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AukSelectListItem(
                        headline = stringResource(R.string.settings_call_incoming_ui),
                        supporting = stringResource(R.string.settings_call_incoming_ui_supporting),
                        leadingIcon = Icons.Outlined.PhoneInTalk,
                        options = listOf(
                            stringResource(R.string.settings_call_incoming_ui_horizontal_swipe) to 0,
                            stringResource(R.string.settings_call_incoming_ui_buttons) to 1,
                            stringResource(R.string.settings_call_incoming_ui_slide_ios) to 2,
                            stringResource(R.string.settings_call_incoming_ui_vertical_swipe) to 3
                        ),
                        selectedValue = incomingCallUI,
                        onValueChange = {
                            incomingCallUI = it
                            prefs.setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, it)
                        },
                        preview = { value -> IncomingCallUiPreview(value) }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_call_answer_volume_up),
                        supporting = stringResource(R.string.settings_call_answer_volume_up_supporting),
                        leadingIcon = Icons.AutoMirrored.Outlined.VolumeUp,
                        checked = answerWithVolumeUp,
                        onCheckedChange = {
                            answerWithVolumeUp = it
                            prefs.setBoolean(PreferenceManager.KEY_ANSWER_WITH_VOLUME_UP, it)
                        }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AukListItem(
                        headline = stringResource(R.string.settings_call_buttons),
                        supporting = stringResource(R.string.settings_call_buttons_supporting),
                        leadingIcon = Icons.Outlined.GridView,
                        onClick = { navigator.navigate(CallButtonsScreenDestination) }
                    )
                    AukSwitchListItem(
                        headline = stringResource(R.string.call_bubble_title),
                        supporting = stringResource(R.string.call_bubble_supporting),
                        leadingIcon = Icons.Outlined.PictureInPictureAlt,
                        checked = callBubbleOn,
                        onCheckedChange = {
                            if (it && !Settings.canDrawOverlays(context)) {
                                showBubblePermission = true
                            } else {
                                prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE, it)
                            }
                        }
                    )
                }
            }

            item {
                AukExpressiveCard {
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_call_auto_redial),
                        supporting = stringResource(R.string.settings_call_auto_redial_supporting),
                        leadingIcon = Icons.Outlined.Replay,
                        checked = autoRedial,
                        onCheckedChange = {
                            autoRedial = it
                            prefs.setBoolean(PreferenceManager.KEY_AUTO_REDIAL_BUSY, it)
                        }
                    )
                    if (autoRedial) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        AukSelectListItem(
                            headline = stringResource(R.string.settings_call_redial_attempts),
                            supporting = stringResource(R.string.settings_call_redial_attempts_supporting),
                            leadingIcon = Icons.Outlined.Refresh,
                            options = listOf(
                                stringResource(R.string.settings_call_redial_attempts_1) to 1,
                                stringResource(R.string.settings_call_redial_attempts_2) to 2,
                                stringResource(R.string.settings_call_redial_attempts_3) to 3,
                                stringResource(R.string.settings_call_redial_attempts_5) to 5,
                                stringResource(R.string.settings_call_redial_attempts_10) to 10
                            ),
                            selectedValue = redialAttempts,
                            onValueChange = {
                                redialAttempts = it
                                prefs.setInt(PreferenceManager.KEY_REDIAL_ATTEMPTS, it)
                            }
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        AukSelectListItem(
                            headline = stringResource(R.string.settings_call_redial_delay),
                            supporting = stringResource(R.string.settings_call_redial_delay_supporting),
                            leadingIcon = Icons.Outlined.Timer,
                            options = listOf(
                                stringResource(R.string.settings_call_redial_delay_1s) to 1000,
                                stringResource(R.string.settings_call_redial_delay_2s) to 2000,
                                stringResource(R.string.settings_call_redial_delay_3s) to 3000,
                                stringResource(R.string.settings_call_redial_delay_5s) to 5000,
                                stringResource(R.string.settings_call_redial_delay_10s) to 10000
                            ),
                            selectedValue = redialDelay,
                            onValueChange = {
                                redialDelay = it
                                prefs.setInt(PreferenceManager.KEY_REDIAL_DELAY, it)
                            }
                        )
                    }
                }
            }

            item {
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_call_waiting),
                        supporting = stringResource(R.string.settings_call_waiting_supporting),
                        leadingIcon = Icons.AutoMirrored.Outlined.PhoneCallback,
                        onClick = { showCallWaitingDialog = true }
                    )
                }
            }

            item {
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_call_background_style),
                        supporting = callBackgroundStyleLabel(callBackgroundStyle),
                        leadingIcon = Icons.Outlined.Gradient,
                        onClick = { showCallBackgroundPicker = true }
                    )
                    // The other styles never show the photo, or show nothing else.
                    if (callBackgroundStyle == PreferenceManager.CALL_BACKGROUND_ANIMATED) {
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_call_background_contact_photo),
                            supporting = stringResource(R.string.settings_call_background_contact_photo_supporting),
                            leadingIcon = Icons.Outlined.AccountCircle,
                            checked = callBackgroundPhoto,
                            onCheckedChange = {
                                callBackgroundPhoto = it
                                prefs.setBoolean(PreferenceManager.KEY_CALL_BACKGROUND_CONTACT_PHOTO, it)
                            }
                        )
                    }
                    AukListItem(
                        headline = stringResource(R.string.settings_call_default_background),
                        supporting = if (defaultCallBg != null) {
                            stringResource(R.string.settings_call_default_background_set)
                        } else {
                            stringResource(R.string.settings_call_default_background_none)
                        },
                        leadingIcon = Icons.Outlined.Wallpaper,
                        onClick = { defaultCallBgLauncher.launch(arrayOf("image/*")) }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .aspectRatio(2f)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        if (defaultCallBg != null) {
                            AsyncImage(
                                model = defaultCallBg,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        if (savingCallBg) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { defaultCallBgLauncher.launch(arrayOf("image/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (defaultCallBg != null) {
                                    stringResource(R.string.settings_call_default_background_change)
                                } else {
                                    stringResource(R.string.settings_call_default_background_choose)
                                }
                            )
                        }
                        if (defaultCallBg != null) {
                            OutlinedButton(
                                onClick = {
                                    CallBackgroundStore.clearDefault(context)
                                    defaultCallBg = null
                                }
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.action_remove))
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_call_default_background_supporting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(100.dp))
            }
        }
    }

    if (showBubblePermission) {
        AukDialog(
            onDismissRequest = { showBubblePermission = false },
            title = stringResource(R.string.call_bubble_title),
            icon = Icons.Outlined.PictureInPictureAlt,
            supportingText = stringResource(R.string.call_bubble_permission, context.applicationInfo.loadLabel(context.packageManager)),
            confirmAction = AukDialogAction(stringResource(R.string.contact_save_open_settings), {
                showBubblePermission = false
                awaitingBubblePermission = true
                val permissionPage = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null))
                try {
                    context.startActivity(permissionPage)
                } catch (e: ActivityNotFoundException) {
                    Journal.failed(e) { "SIMs" }
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }),
            dismissAction = AukDialogAction(stringResource(R.string.action_cancel), { showBubblePermission = false })
        ) {}
    }

    if (showCallBackgroundPicker) {
        CallBackgroundPickerDialog(
            selected = callBackgroundStyle,
            onSelect = {
                callBackgroundStyle = it
                prefs.setInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, it)
            },
            onDismissRequest = { showCallBackgroundPicker = false }
        )
    }

    if (showCallWaitingDialog) {
        val callWaitingOptions = listOf(
            Triple(stringResource(R.string.settings_call_waiting_enable), "*43#", Icons.AutoMirrored.Outlined.PhoneCallback),
            Triple(stringResource(R.string.settings_call_waiting_disable), "#43#", Icons.Outlined.PhoneDisabled),
            Triple(stringResource(R.string.settings_call_waiting_check), "*#43#", Icons.Outlined.Info)
        )
        AukSelectionDialog(
            onDismissRequest = { showCallWaitingDialog = false },
            title = stringResource(R.string.settings_call_waiting),
            icon = Icons.AutoMirrored.Outlined.PhoneCallback,
            items = callWaitingOptions,
            itemLabel = { option -> option.first },
            itemSupporting = { option -> option.second },
            itemIcon = { option -> option.third },
            onItemSelected = { option ->
                showCallWaitingDialog = false
                makeCall(context, option.second)
            }
        )
    }

    if (showSimDialog) {
        // Two SIMs of one carrier go by the same name: the line below it tells them apart.
        val simDetails = rememberSimDetails(simAccounts)
        AukSelectionDialog(
            onDismissRequest = { showSimDialog = false },
            title = stringResource(R.string.settings_call_default_sim),
            icon = Icons.Outlined.SimCard,
            items = (0..simAccounts.size).toList(),
            itemLabel = { sim -> simLabels.getOrNull(sim - 1) ?: askEveryTimeLabel },
            itemSupporting = { sim -> simDetails.getOrNull(sim - 1).orEmpty() },
            itemIcon = { Icons.Outlined.SimCard },
            isSelected = { sim -> sim == defaultSim },
            onItemSelected = { sim ->
                defaultSim = sim
                prefs.setInt("default_sim", sim)
                showSimDialog = false
            }
        )
    }
}

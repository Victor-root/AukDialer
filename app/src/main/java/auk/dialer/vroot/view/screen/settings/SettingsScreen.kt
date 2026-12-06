package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.view.components.AukScaffold
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.DebugCallSimulator
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.getDefaultDialerIntent
import auk.dialer.vroot.controller.util.isAlreadyDefaultDialer
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import org.koin.compose.koinInject
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.*
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun SettingsScreen(
    navigator: DestinationsNavigator
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    var screenshotMode by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, false)) }
    var debugCallNumber by remember {
        mutableStateOf(prefs.getString(PreferenceManager.KEY_DEBUG_CALL_NUMBER, "") ?: "")
    }
    var isDefaultDialer by remember { mutableStateOf(isAlreadyDefaultDialer(context)) }
    val defaultDialerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            isDefaultDialer = isAlreadyDefaultDialer(context)
        }
    }

    AukScaffold(
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom())
                .imePadding(),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_interface_headline),
                        supporting = stringResource(R.string.settings_interface_supporting),
                        leadingIcon = Icons.Outlined.Palette,
                        onClick = { navigator.navigate(InterfaceScreenDestination) }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_app_icon_title),
                        supporting = stringResource(R.string.settings_interface_app_icon_color_supporting),
                        leadingIcon = Icons.Outlined.AppShortcut,
                        onClick = { navigator.navigate(AppIconScreenDestination) }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_sound_vibration_headline),
                        supporting = stringResource(R.string.settings_sound_vibration_supporting),
                        leadingIcon = Icons.AutoMirrored.Outlined.VolumeUp,
                        onClick = { navigator.navigate(SoundVibrationScreenDestination) }
                    )
                }
            }

            item {
                AukExpressiveCard {
                    if (!isDefaultDialer) {
                        AukListItem(
                            headline = stringResource(R.string.settings_default_dialer_headline),
                            supporting = stringResource(R.string.settings_default_dialer_supporting),
                            leadingIcon = Icons.Outlined.Call,
                            onClick = { defaultDialerLauncher.launch(getDefaultDialerIntent(context)) }
                        )
                    }
                    AukListItem(
                        headline = stringResource(R.string.settings_call_settings_headline),
                        supporting = stringResource(R.string.settings_call_settings_supporting),
                        leadingIcon = Icons.Outlined.SimCard,
                        onClick = { navigator.navigate(CallAccountsScreenDestination) }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_call_recording),
                        supporting = stringResource(R.string.settings_call_recording_entry_supporting),
                        leadingIcon = Icons.Outlined.FiberManualRecord,
                        onClick = { navigator.navigate(CallRecordingSettingsScreenDestination) }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_call_voicemail),
                        supporting = stringResource(R.string.settings_call_voicemail_supporting),
                        leadingIcon = Icons.Outlined.Voicemail,
                        onClick = { navigator.navigate(VoicemailScreenDestination) }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_blocked_numbers_headline),
                        supporting = stringResource(R.string.settings_blocked_numbers_supporting),
                        leadingIcon = Icons.Outlined.Block,
                        onClick = { navigator.navigate(BlockedNumbersScreenDestination) }
                    )
                }
            }

            item {
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_backup_restore_headline),
                        supporting = stringResource(R.string.settings_backup_restore_supporting),
                        leadingIcon = Icons.Outlined.Backup,
                        onClick = { navigator.navigate(BackupRestoreScreenDestination) }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_manage_private_contacts),
                        supporting = stringResource(R.string.settings_manage_private_contacts_supporting),
                        leadingIcon = Icons.Outlined.Lock,
                        onClick = { navigator.navigate(PrivateContactsScreenDestination) }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_manage_visibility),
                        supporting = stringResource(R.string.settings_manage_visibility_supporting),
                        leadingIcon = Icons.Outlined.Visibility,
                        onClick = { navigator.navigate(ContactVisibilityScreenDestination) }
                    )
                }
            }

            item {
                AukExpressiveCard {
                    AukSwitchListItem(
                        headline = stringResource(R.string.settings_screenshot_mode),
                        supporting = stringResource(R.string.settings_screenshot_mode_supporting),
                        leadingIcon = Icons.Outlined.Screenshot,
                        checked = screenshotMode,
                        onCheckedChange = {
                            screenshotMode = it
                            prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, it)
                        }
                    )
                    AukListItem(
                        headline = stringResource(R.string.settings_about_headline),
                        supporting = stringResource(R.string.settings_about_supporting),
                        leadingIcon = Icons.Outlined.Info,
                        onClick = { navigator.navigate(AboutScreenDestination) }
                    )
                }
            }

            if (BuildConfig.DEBUG_TOOLS) {
                item {
                    AukExpressiveCard {
                        OutlinedTextField(
                            value = debugCallNumber,
                            onValueChange = {
                                debugCallNumber = it
                                prefs.setString(PreferenceManager.KEY_DEBUG_CALL_NUMBER, it)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            label = { Text(stringResource(R.string.settings_debug_simulate_call_number_label)) },
                            placeholder = { Text(stringResource(R.string.settings_debug_simulate_call_number_placeholder)) },
                            singleLine = true
                        )
                        AukListItem(
                            headline = stringResource(R.string.settings_debug_simulate_call_headline),
                            supporting = stringResource(R.string.settings_debug_simulate_call_supporting),
                            leadingIcon = Icons.Outlined.BugReport,
                            onClick = { DebugCallSimulator.simulateIncomingCall(context, debugCallNumber) }
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.about_copyright),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                )
            }
        }
    }
}

package auk.dialer.vroot.view.screen.settings

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import auk.dialer.vroot.controller.journal.Journal
import android.os.Build
import android.widget.Toast
import auk.dialer.vroot.view.components.rememberClipboardCopy
import auk.dialer.vroot.view.components.LocalSettingsTarget
import auk.dialer.vroot.view.components.SearchTopAppBar
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.screen.HeaderSearchContent
import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.components.AukScaffold
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.controller.DebugCallScenario
import androidx.compose.material.icons.automirrored.outlined.PhoneForwarded
import android.telecom.TelecomManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.DebugCallSimulator
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.getDefaultDialerIntent
import auk.dialer.vroot.controller.util.isAlreadyDefaultDialer
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.components.DebugOnlyBadge
import org.koin.compose.koinInject
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.*
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

@Destination<RootGraph>
@Composable
fun SettingsScreen(
    navigator: DestinationsNavigator
) {
    val listState = rememberSettingsListState(SettingsPage.Main)
    val search = rememberHeaderSearchState()
    val target = LocalSettingsTarget.current
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    var screenshotMode by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, false)) }
    var debugCall by remember { mutableStateOf(DebugCallScenario.load(prefs)) }
    fun setDebugCall(scenario: DebugCallScenario) {
        debugCall = scenario
        scenario.save(prefs)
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
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.Main),
        topBar = {
            SearchTopAppBar(
                title = stringResource(R.string.settings_title),
                search = search,
                placeholder = stringResource(R.string.settings_search_placeholder),
                onBack = { navigator.navigateUp() }
            )
        },
    ) { padding ->
        HeaderSearchContent(
            search = search,
            modifier = Modifier.padding(padding.aukExceptBottom()).fillMaxSize(),
            results = {
                // A result has the title of the row it leads to, and is not that row.
                CompositionLocalProvider(LocalSettingsTarget provides null) {
                    SettingsSearchResults(search.query, isDefaultDialer, padding) { entry, title ->
                        if (!entry.isPage) target?.set(entry.page, title, entry.shownBy?.let(context::getString))
                        val destination = entry.page.destination
                        if (destination == null) search.close() else navigator.navigate(destination)
                    }
                }
            }
        ) {
            // Still there while another page comes over it, whose rows can share a title with the ones here.
            CompositionLocalProvider(LocalSettingsTarget provides target?.takeIf { it.page == SettingsPage.Main }) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = aukScrollContentPadding(16.dp, padding),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item {
                        AukExpressiveCard {
                            SettingsPageIcons(SettingsPage.Interface) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_interface_headline),
                                    supporting = stringResource(R.string.settings_interface_supporting),
                                    leadingIcon = Icons.Outlined.Palette,
                                    onClick = { navigator.navigate(InterfaceScreenDestination) }
                                )
                            }
                            SettingsPageIcons(SettingsPage.Sound) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_sound_vibration_headline),
                                    supporting = stringResource(R.string.settings_sound_vibration_supporting),
                                    leadingIcon = Icons.AutoMirrored.Outlined.VolumeUp,
                                    onClick = { navigator.navigate(SoundVibrationScreenDestination) }
                                )
                            }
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
                            SettingsPageIcons(SettingsPage.Calls) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_call_settings_headline),
                                    supporting = stringResource(R.string.settings_call_settings_supporting),
                                    leadingIcon = Icons.Outlined.SimCard,
                                    onClick = { navigator.navigate(CallAccountsScreenDestination) }
                                )
                            }
                            SettingsPageIcons(SettingsPage.Recording) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_call_recording),
                                    supporting = stringResource(R.string.settings_call_recording_entry_supporting),
                                    leadingIcon = Icons.Outlined.FiberManualRecord,
                                    onClick = { navigator.navigate(CallRecordingSettingsScreenDestination) }
                                )
                            }
                            SettingsPageIcons(SettingsPage.Voicemail) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_call_voicemail),
                                    supporting = stringResource(R.string.settings_call_voicemail_supporting),
                                    leadingIcon = Icons.Outlined.Voicemail,
                                    onClick = { navigator.navigate(VoicemailScreenDestination) }
                                )
                            }
                            SettingsPageIcons(SettingsPage.FakeCall) {
                                AukListItem(
                                    headline = stringResource(R.string.fake_call_title),
                                    supporting = stringResource(R.string.fake_call_supporting),
                                    leadingIcon = Icons.Outlined.TheaterComedy,
                                    onClick = { navigator.navigate(FakeCallScreenDestination) }
                                )
                            }
                            SettingsPageIcons(SettingsPage.Blocked) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_blocked_numbers_headline),
                                    supporting = stringResource(R.string.settings_blocked_numbers_supporting),
                                    leadingIcon = Icons.Outlined.Block,
                                    onClick = { navigator.navigate(BlockedNumbersScreenDestination) }
                                )
                            }
                        }
                    }

                    item {
                        AukExpressiveCard {
                            SettingsPageIcons(SettingsPage.Backup) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_backup_restore_headline),
                                    supporting = stringResource(R.string.settings_backup_restore_supporting),
                                    leadingIcon = Icons.Outlined.Backup,
                                    onClick = { navigator.navigate(BackupRestoreScreenDestination) }
                                )
                            }
                            SettingsPageIcons(SettingsPage.PrivateContacts) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_manage_private_contacts),
                                    supporting = stringResource(R.string.settings_manage_private_contacts_supporting),
                                    leadingIcon = Icons.Outlined.Lock,
                                    onClick = { navigator.navigate(PrivateContactsScreenDestination) }
                                )
                            }
                            SettingsPageIcons(SettingsPage.Visibility) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_manage_visibility),
                                    supporting = stringResource(R.string.settings_manage_visibility_supporting),
                                    leadingIcon = Icons.Outlined.Visibility,
                                    onClick = { navigator.navigate(ContactVisibilityScreenDestination) }
                                )
                            }
                            NewContactStorageSetting()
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
                            SettingsPageIcons(SettingsPage.About) {
                                AukListItem(
                                    headline = stringResource(R.string.settings_about_headline),
                                    supporting = stringResource(R.string.settings_about_supporting),
                                    leadingIcon = Icons.Outlined.Info,
                                    onClick = { navigator.navigate(AboutScreenDestination) }
                                )
                            }
                        }
                    }

                    if (BuildConfig.DEBUG_TOOLS) {
                        item {
                            AukExpressiveCard {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DebugOnlyBadge()
                                    Text(
                                        text = stringResource(R.string.settings_debug_section),
                                        modifier = Modifier.padding(start = 8.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DebugCallSettings(debugCall, ::setDebugCall)
                                AukListItem(
                                    headline = stringResource(R.string.settings_debug_simulate_call_headline),
                                    supporting = stringResource(R.string.settings_debug_simulate_call_supporting),
                                    leadingIcon = Icons.Outlined.BugReport,
                                    onClick = { DebugCallSimulator.simulateIncomingCall(context, debugCall) }
                                )
                                AukListItem(
                                    headline = stringResource(R.string.settings_debug_notifications),
                                    supporting = stringResource(R.string.settings_debug_notifications_supporting),
                                    leadingIcon = Icons.Outlined.Notifications,
                                    onClick = { DebugCallSimulator.showNotifications(context, prefs) }
                                )
                            }
                        }
                        item { JournalCard() }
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
    }
}

/** Copies the journal of what the app and the phone did, for a tester to send. */
@Composable
private fun JournalCard() {
    val context = LocalContext.current
    val copyToClipboard = rememberClipboardCopy()
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.settings_debug_journal_copied)
    AukExpressiveCard {
        AukListItem(
            headline = stringResource(R.string.settings_debug_journal),
            supporting = stringResource(R.string.settings_debug_journal_supporting),
            leadingIcon = Icons.Outlined.ContentCopy,
            onClick = {
                scope.launch {
                    copyToClipboard(withContext(Dispatchers.IO) { Journal.forGitHub(context.applicationContext) })
                    // Android tells of it itself since 13.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }
}

/** Everything the simulated incoming call can be made to show, for the debug tools. */
@Composable
private fun DebugCallSettings(scenario: DebugCallScenario, onChange: (DebugCallScenario) -> Unit) {
    val seconds = stringResource(R.string.settings_debug_call_seconds)
    val presentations = listOf(
        stringResource(R.string.settings_debug_call_presentation_shown) to TelecomManager.PRESENTATION_ALLOWED,
        stringResource(R.string.settings_debug_call_presentation_hidden) to TelecomManager.PRESENTATION_RESTRICTED,
        stringResource(R.string.settings_debug_call_presentation_unknown) to TelecomManager.PRESENTATION_UNKNOWN,
        stringResource(R.string.settings_debug_call_presentation_payphone) to TelecomManager.PRESENTATION_PAYPHONE
    )
    val sims = listOf(
        stringResource(R.string.settings_debug_call_sim_line) to 0,
        stringResource(R.string.call_screen_sim_label, "1") to 1,
        stringResource(R.string.call_screen_sim_label, "2") to 2
    )
    val forwardings = listOf(
        stringResource(R.string.settings_debug_call_forwarding_none) to DebugCallScenario.FORWARDING_NONE,
        stringResource(R.string.settings_debug_call_forwarding_notice) to DebugCallScenario.FORWARDING_NOTICE,
        stringResource(R.string.settings_debug_call_forwarding_number) to DebugCallScenario.FORWARDING_FROM_NUMBER
    )
    val delays = listOf(stringResource(R.string.settings_debug_call_delay_none) to 0) +
        listOf(5, 10, 30).map { String.format(seconds, it) to it }
    val hangUps = listOf(stringResource(R.string.settings_debug_call_hang_up_never) to 0) +
        listOf(5, 15, 30).map { String.format(seconds, it) to it }
    val secondCalls = listOf(stringResource(R.string.settings_debug_call_second_never) to 0) +
        listOf(5, 10, 30).map { String.format(seconds, it) to it }
    // Each row shows its current choice.
    fun List<Pair<String, Int>>.labelOf(value: Int) = firstOrNull { it.second == value }?.first

    OutlinedTextField(
        value = scenario.number,
        onValueChange = { onChange(scenario.copy(number = it)) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        label = { Text(stringResource(R.string.settings_debug_simulate_call_number_label)) },
        placeholder = { Text(stringResource(R.string.settings_debug_simulate_call_number_placeholder)) },
        singleLine = true
    )
    AukSelectListItem(
        headline = stringResource(R.string.settings_debug_call_presentation),
        supporting = presentations.labelOf(scenario.presentation),
        leadingIcon = Icons.Outlined.VisibilityOff,
        options = presentations,
        selectedValue = scenario.presentation,
        onValueChange = { onChange(scenario.copy(presentation = it)) }
    )
    AukSelectListItem(
        headline = stringResource(R.string.settings_debug_call_sim),
        supporting = sims.labelOf(scenario.sim),
        leadingIcon = Icons.Outlined.SimCard,
        options = sims,
        selectedValue = scenario.sim,
        onValueChange = { onChange(scenario.copy(sim = it)) }
    )
    AukSelectListItem(
        headline = stringResource(R.string.settings_debug_call_forwarding),
        supporting = forwardings.labelOf(scenario.forwarding),
        leadingIcon = Icons.AutoMirrored.Outlined.PhoneForwarded,
        options = forwardings,
        selectedValue = scenario.forwarding,
        onValueChange = { onChange(scenario.copy(forwarding = it)) }
    )
    if (scenario.forwarding == DebugCallScenario.FORWARDING_FROM_NUMBER) {
        OutlinedTextField(
            value = scenario.forwardedFrom,
            onValueChange = { onChange(scenario.copy(forwardedFrom = it)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            label = { Text(stringResource(R.string.settings_debug_call_forwarded_from)) },
            placeholder = { Text("0412345678") },
            singleLine = true
        )
    }
    AukSelectListItem(
        headline = stringResource(R.string.settings_debug_call_delay),
        supporting = delays.labelOf(scenario.delaySeconds),
        leadingIcon = Icons.Outlined.Timer,
        options = delays,
        selectedValue = scenario.delaySeconds,
        onValueChange = { onChange(scenario.copy(delaySeconds = it)) }
    )
    AukSelectListItem(
        headline = stringResource(R.string.settings_debug_call_hang_up),
        supporting = hangUps.labelOf(scenario.hangUpAfterSeconds),
        leadingIcon = Icons.Outlined.CallEnd,
        options = hangUps,
        selectedValue = scenario.hangUpAfterSeconds,
        onValueChange = { onChange(scenario.copy(hangUpAfterSeconds = it)) }
    )
    AukSelectListItem(
        headline = stringResource(R.string.settings_debug_call_second),
        supporting = secondCalls.labelOf(scenario.secondCallAfterSeconds),
        leadingIcon = Icons.Outlined.Call,
        options = secondCalls,
        selectedValue = scenario.secondCallAfterSeconds,
        onValueChange = { onChange(scenario.copy(secondCallAfterSeconds = it)) }
    )
    if (scenario.secondCallAfterSeconds > 0) {
        OutlinedTextField(
            value = scenario.secondCallNumber,
            onValueChange = { onChange(scenario.copy(secondCallNumber = it)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            label = { Text(stringResource(R.string.settings_debug_call_second_number)) },
            placeholder = { Text(DebugCallSimulator.SECOND_CALLER_NUMBER) },
            singleLine = true
        )
    }
}

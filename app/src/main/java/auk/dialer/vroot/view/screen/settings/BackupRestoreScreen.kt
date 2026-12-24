package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.components.AukScaffold
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.BackupViewModel
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.view.components.AukConfirmationDialog
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinActivityViewModel
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

/** What a contact file goes by: Android gives a saved .vcf the second type. */
internal val VCARD_TYPES = arrayOf("text/vcard", "text/x-vcard")

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun BackupRestoreScreen(
    navigator: DestinationsNavigator
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel: BackupViewModel = koinActivityViewModel()
    val contactsVM: ContactsViewModel = koinActivityViewModel()
    val status by viewModel.status.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showStandardizeConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(status) {
        status?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatus()
        }
    }

    val exportContactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/vcard")
    ) { uri ->
        uri?.let { viewModel.exportContacts(context, it) }
    }

    val importContactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importContacts(context, it) }
    }

    val exportLogsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { viewModel.exportCallLogs(context, it) }
    }

    val importLogsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importCallLogs(context, it) }
    }

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.Backup),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_backup_title)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            state = rememberSettingsListState(SettingsPage.Backup),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Text(
                    stringResource(R.string.settings_backup_contacts_header),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.height(8.dp))
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_backup_export_contacts),
                        supporting = stringResource(R.string.settings_backup_export_contacts_supporting),
                        leadingIcon = Icons.Outlined.FileUpload,
                        onClick = { exportContactsLauncher.launch("contacts_backup.vcf") }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AukListItem(
                        headline = stringResource(R.string.settings_backup_import_contacts),
                        supporting = stringResource(R.string.settings_backup_import_contacts_supporting),
                        leadingIcon = Icons.Outlined.FileDownload,
                        onClick = { importContactsLauncher.launch(VCARD_TYPES) }
                    )
                }
            }

            item {
                Text(
                    stringResource(R.string.settings_backup_call_logs_header),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.height(8.dp))
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_backup_export_logs),
                        supporting = stringResource(R.string.settings_backup_export_logs_supporting),
                        leadingIcon = Icons.Outlined.History,
                        onClick = { exportLogsLauncher.launch("call_logs_backup.json") }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AukListItem(
                        headline = stringResource(R.string.settings_backup_import_logs),
                        supporting = stringResource(R.string.settings_backup_import_logs_supporting),
                        leadingIcon = Icons.Outlined.Restore,
                        onClick = { importLogsLauncher.launch(arrayOf("application/json")) }
                    )
                }
            }

            item {
                Text(
                    stringResource(R.string.settings_manage_contacts_headline),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.height(8.dp))
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.settings_manage_standardize_numbers),
                        supporting = stringResource(R.string.settings_manage_standardize_numbers_supporting),
                        leadingIcon = Icons.Outlined.Numbers,
                        onClick = { showStandardizeConfirm = true }
                    )
                }
            }
        }
    }

    if (showStandardizeConfirm) {
        val completedMessage = stringResource(R.string.settings_manage_standardize_completed)
        AukConfirmationDialog(
            onDismissRequest = { showStandardizeConfirm = false },
            onConfirm = {
                showStandardizeConfirm = false
                contactsVM.formatAllPhoneNumbers()
                scope.launch {
                    snackbarHostState.showSnackbar(completedMessage)
                }
            },
            title = stringResource(R.string.settings_manage_standardize_numbers),
            message = stringResource(R.string.settings_manage_standardize_confirm_message),
            confirmLabel = stringResource(R.string.action_confirm),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Outlined.Numbers
        )
    }
}

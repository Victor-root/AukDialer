package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.icu.text.DisplayContext
import android.icu.text.MeasureFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.fakecall.FakeCallAudio
import auk.dialer.vroot.controller.fakecall.FakeCallLauncherShortcut
import auk.dialer.vroot.controller.fakecall.FakeCallTileService
import auk.dialer.vroot.controller.fakecall.FakeCallTriggerActivity
import auk.dialer.vroot.controller.fakecall.FakeCalls
import auk.dialer.vroot.controller.fakecall.VolumeButtonsService
import auk.dialer.vroot.controller.fakecall.VolumeGesture
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.isUnrestrictedInBackground
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.view.components.AukDialogAction
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.components.BackgroundActivityListItem
import auk.dialer.vroot.view.components.LocalPrivacyMask
import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

private val DelaysInSeconds = listOf(0, 10, 30, 60, 120, 300, 600, 900, 1800, 3600)

/** Who the fake call comes from, when it rings, what is heard, and the ways to start it unseen. */
@Destination<RootGraph>
@Composable
fun FakeCallScreen(
    navigator: DestinationsNavigator
) {
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    val fakeCalls = koinInject<FakeCalls>()
    val audio = koinInject<FakeCallAudio>()
    val scope = rememberCoroutineScope()
    val settingsState by prefs.settingsChanged.collectAsState()

    val name = remember(settingsState) { fakeCalls.callerName }
    val number = remember(settingsState) { fakeCalls.callerNumber }
    val delaySeconds = remember(settingsState) { fakeCalls.delaySeconds }
    val audioName = remember(settingsState) { audio.name }
    val repeat = remember(settingsState) { prefs.getBoolean(PreferenceManager.KEY_FAKE_CALL_REPEAT, true) }
    val gesture = remember(settingsState) { VolumeButtonsService.gesture(prefs) }
    val scheduledAt = rememberScheduledAt(fakeCalls, settingsState)

    // Changed in Android's own settings, so looked at again on coming back from there.
    var gestureReady by remember { mutableStateOf(true) }
    var runsInBackground by remember { mutableStateOf(isUnrestrictedInBackground(context)) }
    LifecycleResumeEffect(gesture) {
        gestureReady = isReady(context, gesture)
        runsInBackground = isUnrestrictedInBackground(context)
        onPauseOrDispose { }
    }
    var launcherShortcut by remember { mutableStateOf(FakeCallLauncherShortcut.isOn(context)) }
    var editingCaller by rememberSaveable { mutableStateOf(false) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                if (!withContext(Dispatchers.IO) { audio.set(uri) }) {
                    Toast.makeText(context, R.string.fake_call_audio_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.FakeCall),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.fake_call_title)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = rememberSettingsListState(SettingsPage.FakeCall),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding.aukExceptBottom()),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                AukExpressiveCard {
                    BackgroundActivityListItem(R.string.fake_call_background, done = runsInBackground)
                }
            }

            // The rest waits for it: a call that may not ring is worse than none.
            item {
                AukExpressiveCard {
                    AukListItem(
                        headline = stringResource(R.string.fake_call_caller),
                        supporting = callerSummary(name, number),
                        leadingIcon = Icons.Outlined.Person,
                        enabled = runsInBackground,
                        onClick = { editingCaller = true }
                    )
                    RowDivider()
                    AukSelectListItem(
                        headline = stringResource(R.string.fake_call_delay),
                        supporting = delayLabel(delaySeconds),
                        leadingIcon = Icons.Outlined.Timer,
                        enabled = runsInBackground,
                        options = DelaysInSeconds.map { delayLabel(it) to it },
                        selectedValue = delaySeconds,
                        onValueChange = { prefs.setInt(PreferenceManager.KEY_FAKE_CALL_DELAY, it) }
                    )
                    RowDivider()
                    AukListItem(
                        headline = stringResource(R.string.fake_call_audio),
                        supporting = audioName ?: stringResource(R.string.fake_call_audio_none),
                        leadingIcon = Icons.Outlined.RecordVoiceOver,
                        enabled = runsInBackground,
                        onClick = {
                            try {
                                audioPicker.launch(arrayOf("audio/*"))
                            } catch (e: ActivityNotFoundException) {
                                Journal.failed(e) { "fake call" }
                                Toast.makeText(context, R.string.fake_call_audio_no_picker, Toast.LENGTH_LONG).show()
                            }
                        },
                        trailingContent = if (audioName == null) null else {
                            {
                                IconButton(onClick = audio::remove, enabled = runsInBackground) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = stringResource(R.string.fake_call_audio_remove),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    )
                    if (audioName != null) {
                        RowDivider()
                        AukSwitchListItem(
                            headline = stringResource(R.string.fake_call_repeat),
                            supporting = stringResource(R.string.fake_call_repeat_supporting),
                            leadingIcon = Icons.Outlined.Repeat,
                            enabled = runsInBackground,
                            checked = repeat,
                            onCheckedChange = { prefs.setBoolean(PreferenceManager.KEY_FAKE_CALL_REPEAT, it) }
                        )
                    }
                }
            }

            item {
                AukExpressiveCard {
                    AukListItem(
                        headline = if (scheduledAt == null) stringResource(R.string.fake_call_start) else stringResource(R.string.fake_call_cancel),
                        supporting = scheduledAt?.let {
                            stringResource(R.string.fake_call_planned, DateFormat.getTimeFormat(context).format(Date(it)))
                        } ?: startsInLabel(delaySeconds),
                        leadingIcon = if (scheduledAt == null) Icons.Outlined.PhoneInTalk else Icons.Outlined.Close,
                        enabled = runsInBackground || scheduledAt != null,
                        onClick = { if (scheduledAt == null) fakeCalls.start() else fakeCalls.cancel() }
                    )
                }
            }

            item {
                AukExpressiveCard(title = stringResource(R.string.fake_call_shortcuts)) {
                    AukSelectListItem(
                        headline = stringResource(R.string.fake_call_gesture),
                        supporting = if (gesture == VolumeGesture.None) stringResource(R.string.fake_call_gesture_hint) else stringResource(gesture.label),
                        leadingIcon = Icons.Outlined.TouchApp,
                        enabled = runsInBackground,
                        options = VolumeGesture.entries.map { stringResource(it.label) to it.value },
                        selectedValue = gesture.value,
                        onValueChange = { prefs.setInt(PreferenceManager.KEY_FAKE_CALL_GESTURE, it) },
                        optionSupporting = VolumeGesture.entries.associate { it.value to stringResource(it.hint) }::getValue
                    )
                    if (!gestureReady) {
                        AukListItem(
                            headline = stringResource(R.string.fake_call_turn_on),
                            // Android 10 has no accessibility shortcut for a page of an app.
                            supporting = if (gesture == VolumeGesture.BothHeld && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                stringResource(
                                    R.string.fake_call_turn_on_both,
                                    stringResource(R.string.fake_call_service_label),
                                    stringResource(R.string.fake_call_title)
                                )
                            } else {
                                stringResource(R.string.fake_call_turn_on_service, stringResource(R.string.fake_call_service_label))
                            },
                            leadingIcon = Icons.Outlined.SettingsAccessibility,
                            enabled = runsInBackground,
                            onClick = { openAccessibilitySettings(context) }
                        )
                    }
                    RowDivider()
                    AukListItem(
                        headline = stringResource(R.string.fake_call_tile),
                        supporting = stringResource(R.string.fake_call_tile_supporting),
                        leadingIcon = Icons.Outlined.DashboardCustomize,
                        enabled = runsInBackground,
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                FakeCallTileService.offer(context)
                            } else {
                                Toast.makeText(context, R.string.fake_call_tile_manual, Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                    RowDivider()
                    AukSwitchListItem(
                        headline = stringResource(R.string.fake_call_launcher),
                        supporting = stringResource(R.string.fake_call_launcher_supporting),
                        leadingIcon = Icons.Outlined.AppShortcut,
                        enabled = runsInBackground,
                        checked = launcherShortcut,
                        onCheckedChange = {
                            FakeCallLauncherShortcut.set(context, it)
                            launcherShortcut = FakeCallLauncherShortcut.isOn(context)
                        }
                    )
                }
            }
        }
    }

    if (editingCaller) {
        CallerDialog(
            initialName = name,
            initialNumber = number,
            onDismissRequest = { editingCaller = false },
            onSave = { newName, newNumber ->
                prefs.setString(PreferenceManager.KEY_FAKE_CALL_NAME, newName.trim())
                prefs.setString(PreferenceManager.KEY_FAKE_CALL_NUMBER, newNumber.trim())
                editingCaller = false
            }
        )
    }
}

/** When the call waited for rings, null again once that time has come. */
@Composable
private fun rememberScheduledAt(fakeCalls: FakeCalls, settingsState: Int): Long? {
    var scheduledAt by remember(settingsState) { mutableStateOf(fakeCalls.scheduledAt) }
    LaunchedEffect(scheduledAt) {
        val at = scheduledAt ?: return@LaunchedEffect
        delay(at - System.currentTimeMillis())
        scheduledAt = null
    }
    return scheduledAt
}

@Composable
private fun callerSummary(name: String, number: String): String {
    val privacy = LocalPrivacyMask.current
    return listOfNotNull(
        name.takeIf { it.isNotBlank() }?.let { privacy.name(it) },
        number.takeIf { it.isNotBlank() }?.let { privacy.number(it) }
    ).joinToString(" · ").ifEmpty { stringResource(R.string.label_unknown_number) }
}

@Composable
private fun delayLabel(seconds: Int): String {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    return when {
        seconds == 0 -> stringResource(R.string.fake_call_now)
        seconds < 60 -> duration(locale, seconds, MeasureUnit.SECOND)
        seconds < 3600 -> duration(locale, seconds / 60, MeasureUnit.MINUTE)
        else -> duration(locale, seconds / 3600, MeasureUnit.HOUR)
    }
}

/** "In 10 seconds", under the row that starts the call. */
@Composable
private fun startsInLabel(seconds: Int): String {
    if (seconds == 0) return stringResource(R.string.fake_call_now)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val (amount, unit) = when {
        seconds < 60 -> seconds to RelativeDateTimeFormatter.RelativeUnit.SECONDS
        seconds < 3600 -> seconds / 60 to RelativeDateTimeFormatter.RelativeUnit.MINUTES
        else -> seconds / 3600 to RelativeDateTimeFormatter.RelativeUnit.HOURS
    }
    return RelativeDateTimeFormatter.getInstance(
        ULocale.forLocale(locale), null, RelativeDateTimeFormatter.Style.LONG, DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE
    ).format(amount.toDouble(), RelativeDateTimeFormatter.Direction.NEXT, unit)
}

private fun duration(locale: Locale, amount: Int, unit: MeasureUnit): String =
    MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).format(Measure(amount, unit))

@Composable
private fun RowDivider() = HorizontalDivider(
    Modifier.padding(horizontal = 16.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
)

/** A name and a number to ring under, typed in or taken from a contact. */
@Composable
private fun CallerDialog(
    initialName: String,
    initialNumber: String,
    onDismissRequest: () -> Unit,
    onSave: (name: String, number: String) -> Unit
) {
    val contactsVM: ContactsViewModel = koinActivityViewModel()
    val contacts by contactsVM.allContacts.collectAsState()
    var name by rememberSaveable { mutableStateOf(initialName) }
    var number by rememberSaveable { mutableStateOf(initialNumber) }
    var pickingContact by rememberSaveable { mutableStateOf(false) }

    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.fake_call_caller),
        icon = Icons.Outlined.Person,
        confirmAction = AukDialogAction(stringResource(R.string.action_save), { onSave(name, number) }),
        dismissAction = AukDialogAction(stringResource(R.string.action_cancel), onDismissRequest)
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.fake_call_caller_name)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        OutlinedTextField(
            value = number,
            onValueChange = { number = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.fake_call_caller_number)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        AukListItem(
            headline = stringResource(R.string.fake_call_choose_contact),
            leadingIcon = Icons.Outlined.Contacts,
            onClick = { pickingContact = true }
        )
    }

    if (pickingContact) {
        ContactPickerDialog(
            contacts = contacts,
            onDismissRequest = { pickingContact = false },
            onContactSelected = { contact ->
                name = contact.name
                number = contact.phoneNumbers.firstOrNull().orEmpty()
            }
        )
    }
}

private val VolumeGesture.label: Int
    get() = when (this) {
        VolumeGesture.None -> R.string.fake_call_gesture_none
        VolumeGesture.BothHeld -> R.string.fake_call_gesture_both_held
        VolumeGesture.UpHeld -> R.string.fake_call_gesture_up_held
        VolumeGesture.DownHeld -> R.string.fake_call_gesture_down_held
        VolumeGesture.UpTwice -> R.string.fake_call_gesture_up_twice
        VolumeGesture.DownTwice -> R.string.fake_call_gesture_down_twice
        VolumeGesture.UpThrice -> R.string.fake_call_gesture_up_thrice
        VolumeGesture.DownThrice -> R.string.fake_call_gesture_down_thrice
        VolumeGesture.UpDownTwice -> R.string.fake_call_gesture_up_down_twice
    }

private val VolumeGesture.hint: Int
    get() = when {
        this == VolumeGesture.None -> R.string.fake_call_gesture_none_hint
        this == VolumeGesture.BothHeld -> R.string.fake_call_gesture_both_hint
        held != null -> R.string.fake_call_gesture_held_hint
        else -> R.string.fake_call_gesture_presses_hint
    }

/** Whether Android has what [gesture] needs turned on. */
private fun isReady(context: Context, gesture: VolumeGesture): Boolean = when (gesture) {
    VolumeGesture.None -> true
    VolumeGesture.BothHeld -> runCatching {
        Settings.Secure.getString(context.contentResolver, "accessibility_shortcut_target_service")
    }.noted { "fake call" }.getOrNull().orEmpty().contains(FakeCallTriggerActivity::class.java.name) || VolumeButtonsService.isOn(context)
    else -> VolumeButtonsService.isOn(context)
}

private fun openAccessibilitySettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    } catch (e: ActivityNotFoundException) {
        Journal.failed(e) { "fake call" }
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

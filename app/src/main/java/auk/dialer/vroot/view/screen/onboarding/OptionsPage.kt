package auk.dialer.vroot.view.screen.onboarding

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallRecorder
import auk.dialer.vroot.controller.CarrierSetup
import auk.dialer.vroot.controller.VoicemailViewModel
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSmallProgressIndicator
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.screen.voicemailStatusTitle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

/** What is left to taste: the dial pad's sound and feel, call recording, the visual voicemail. */
@Composable
internal fun OptionsPage() {
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    val voicemail: VoicemailViewModel = koinActivityViewModel()
    var dtmfTone by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_DTMF_TONE, true)) }
    var dialpadVibration by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_DIALPAD_VIBRATION, true)) }
    var callRecording by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING, false)) }
    val carrierSetup by voicemail.carrierSetup.collectAsState()
    // Only a refused SMS permission is known here rather than from the carrier.
    var smsDenied by remember { mutableStateOf(false) }
    // A tab that can only stay empty is put away, and one that works brought back; the tab
    // settings can undo either.
    LaunchedEffect(carrierSetup) {
        val works = when (carrierSetup) {
            CarrierSetup.Working -> true
            is CarrierSetup.Failed -> false
            else -> return@LaunchedEffect
        }
        val hidden = prefs.getHiddenBottomNavTabs()
        prefs.setHiddenBottomNavTabs(
            if (works) hidden - PreferenceManager.TAB_VOICEMAIL else hidden + PreferenceManager.TAB_VOICEMAIL
        )
    }

    fun requestVoicemail() {
        smsDenied = false
        voicemail.setUpWithCarrier()
    }
    // The request goes out as a hidden SMS, which the system only sends with this permission.
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestVoicemail() else smsDenied = true
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    AukExpressiveCard {
        AukSwitchListItem(
            headline = stringResource(R.string.settings_sound_dtmf_tone),
            supporting = stringResource(R.string.settings_sound_dtmf_tone_supporting),
            leadingIcon = Icons.Outlined.Audiotrack,
            checked = dtmfTone,
            onCheckedChange = {
                dtmfTone = it
                prefs.setBoolean(PreferenceManager.KEY_DTMF_TONE, it)
            }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        AukSwitchListItem(
            headline = stringResource(R.string.settings_sound_dialpad_vibration),
            supporting = stringResource(R.string.settings_sound_dialpad_vibration_supporting),
            leadingIcon = Icons.Outlined.Vibration,
            checked = dialpadVibration,
            onCheckedChange = {
                dialpadVibration = it
                prefs.setBoolean(PreferenceManager.KEY_DIALPAD_VIBRATION, it)
            }
        )
    }
    AukExpressiveCard {
        AukSwitchListItem(
            headline = stringResource(R.string.settings_call_recording),
            supporting = stringResource(R.string.onboarding_options_recording_supporting),
            leadingIcon = Icons.Outlined.FiberManualRecord,
            checked = callRecording,
            onCheckedChange = { enabled ->
                if (enabled && !CallRecorder.hasPermission(context)) {
                    microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                }
                callRecording = enabled
                prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, enabled)
            }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        val inProgress = carrierSetup == CarrierSetup.Waiting || carrierSetup == CarrierSetup.Activating ||
            carrierSetup == CarrierSetup.Checking
        AukListItem(
            headline = stringResource(R.string.onboarding_options_voicemail),
            supporting = if (smsDenied) stringResource(R.string.settings_voicemail_visual_setup_denied)
            else carrierSetupText(carrierSetup),
            leadingIcon = Icons.Outlined.CloudSync,
            enabled = !inProgress,
            trailingContent = when {
                inProgress -> ({ AukSmallProgressIndicator() })
                carrierSetup == CarrierSetup.Working -> ({
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                })
                else -> null
            },
            onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                    requestVoicemail()
                } else {
                    smsPermission.launch(Manifest.permission.SEND_SMS)
                }
            }
        )
    }
}

/** What became of the request, in place of what the row offers before it is made. */
@Composable
private fun carrierSetupText(setup: CarrierSetup?): String = when (setup) {
    null -> stringResource(R.string.settings_voicemail_visual_setup_supporting)
    CarrierSetup.Waiting -> stringResource(R.string.onboarding_options_voicemail_waiting)
    CarrierSetup.Activating -> stringResource(R.string.onboarding_options_voicemail_activating)
    CarrierSetup.Checking -> stringResource(R.string.onboarding_options_voicemail_checking)
    CarrierSetup.Working -> stringResource(R.string.onboarding_options_voicemail_working)
    CarrierSetup.NoAnswer -> stringResource(R.string.onboarding_options_voicemail_no_answer)
    is CarrierSetup.Failed -> {
        val reason = setup.reason?.let { stringResource(voicemailStatusTitle(it)) }
            ?: stringResource(R.string.settings_voicemail_visual_setup_failed)
        "$reason. " + stringResource(R.string.onboarding_options_voicemail_tab_hidden)
    }
}

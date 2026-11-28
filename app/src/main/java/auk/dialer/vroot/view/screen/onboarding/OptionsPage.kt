package auk.dialer.vroot.view.screen.onboarding

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.runtime.Composable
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
import auk.dialer.vroot.controller.VoicemailViewModel
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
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
    // What the carrier made of the request, said in place of what the row offers.
    var voicemailResult by remember { mutableStateOf<Int?>(null) }

    fun requestVoicemail() {
        voicemail.requestProvisioning { anySent ->
            voicemailResult = if (anySent) R.string.settings_voicemail_visual_setup_sent else R.string.settings_voicemail_visual_setup_failed
        }
    }
    // The request goes out as a hidden SMS, which the system only sends with this permission.
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestVoicemail() else voicemailResult = R.string.settings_voicemail_visual_setup_denied
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    OnboardingPage(
        title = stringResource(R.string.onboarding_options_title),
        description = stringResource(R.string.onboarding_options_description),
        icon = Icons.Outlined.Tune
    ) {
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
            AukListItem(
                headline = stringResource(R.string.onboarding_options_voicemail),
                supporting = stringResource(voicemailResult ?: R.string.settings_voicemail_visual_setup_supporting),
                leadingIcon = Icons.Outlined.CloudSync,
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
}

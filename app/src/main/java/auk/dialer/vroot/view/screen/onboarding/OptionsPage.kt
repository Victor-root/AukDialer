package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.ShizukuBridge
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.screen.settings.CarrierSetupListItem
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** What is left to taste: the dial pad's sound and feel, call recording, the visual voicemail. */
@Composable
internal fun OptionsPage() {
    val prefs = koinInject<PreferenceManager>()
    var dtmfTone by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_DTMF_TONE, true)) }
    var dialpadVibration by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_DIALPAD_VIBRATION, true)) }
    var callRecording by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING, false)) }
    // What Shizuku made of it, said in place of what the row offers.
    var recordingNote by remember { mutableStateOf<Int?>(null) }
    var askingShizuku by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun setRecording(enabled: Boolean) {
        callRecording = enabled
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, enabled)
    }

    // Recording takes both sides of the call through Shizuku: it is only switched on once Shizuku
    // is there and lets the app in, and otherwise left off with why.
    fun enableRecording() {
        scope.launch {
            ShizukuBridge.refresh()
            val status = ShizukuBridge.status.value
            askingShizuku = status == ShizukuBridge.Status.NeedsPermission
            val granted = ShizukuBridge.askPermission()
            askingShizuku = false
            setRecording(granted)
            recordingNote = when {
                granted -> R.string.onboarding_options_recording_ready
                status == ShizukuBridge.Status.Unavailable -> R.string.onboarding_options_recording_unavailable
                else -> R.string.onboarding_options_recording_denied
            }
        }
    }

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
            supporting = stringResource(
                if (askingShizuku) R.string.onboarding_options_recording_asking
                else recordingNote ?: R.string.onboarding_options_recording_supporting
            ),
            leadingIcon = Icons.Outlined.FiberManualRecord,
            checked = callRecording,
            enabled = !askingShizuku,
            onCheckedChange = { enabled ->
                if (enabled) {
                    enableRecording()
                } else {
                    setRecording(false)
                    recordingNote = null
                }
            }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        CarrierSetupListItem(
            headline = stringResource(R.string.onboarding_options_voicemail),
            supporting = stringResource(R.string.settings_voicemail_visual_setup_supporting)
        )
    }
}

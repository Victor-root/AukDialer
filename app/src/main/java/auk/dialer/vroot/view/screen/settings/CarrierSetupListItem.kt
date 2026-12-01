package auk.dialer.vroot.view.screen.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CarrierSetup
import auk.dialer.vroot.controller.VoicemailViewModel
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSmallProgressIndicator
import auk.dialer.vroot.view.screen.voicemailStatusTitle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * The row that sets visual voicemail up with the carrier, then says, in place of [supporting],
 * how it goes: waiting for the carrier, reaching the mailbox, and whether it works in the end.
 */
@Composable
fun CarrierSetupListItem(headline: String, supporting: String) {
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    val voicemail: VoicemailViewModel = koinActivityViewModel()
    val setup by voicemail.carrierSetup.collectAsState()
    // Only a refused SMS permission is known here rather than from the carrier.
    var smsDenied by remember { mutableStateOf(false) }

    // A tab that can only stay empty is put away, and one that works brought back; the tab
    // settings can undo either.
    LaunchedEffect(setup) {
        val works = when (setup) {
            CarrierSetup.Working -> true
            is CarrierSetup.Failed -> false
            else -> return@LaunchedEffect
        }
        val hidden = prefs.getHiddenBottomNavTabs()
        prefs.setHiddenBottomNavTabs(
            if (works) hidden - PreferenceManager.TAB_VOICEMAIL else hidden + PreferenceManager.TAB_VOICEMAIL
        )
    }

    fun start() {
        smsDenied = false
        voicemail.setUpWithCarrier()
    }
    // The request goes out as a hidden SMS, which the system only sends with this permission.
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else smsDenied = true
    }

    val inProgress = setup == CarrierSetup.Waiting || setup == CarrierSetup.Activating || setup == CarrierSetup.Checking
    AukListItem(
        headline = headline,
        supporting = if (smsDenied) stringResource(R.string.settings_voicemail_visual_setup_denied)
        else setup?.let { carrierSetupText(it) } ?: supporting,
        leadingIcon = Icons.Outlined.CloudSync,
        enabled = !inProgress,
        trailingContent = when {
            inProgress -> ({ AukSmallProgressIndicator() })
            setup == CarrierSetup.Working -> ({
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            })
            else -> null
        },
        onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                start()
            } else {
                smsPermission.launch(Manifest.permission.SEND_SMS)
            }
        }
    )
}

/** What became of the request. */
@Composable
private fun carrierSetupText(setup: CarrierSetup): String = when (setup) {
    CarrierSetup.Waiting -> stringResource(R.string.voicemail_setup_waiting)
    CarrierSetup.Activating -> stringResource(R.string.voicemail_setup_activating)
    CarrierSetup.Checking -> stringResource(R.string.voicemail_setup_checking)
    CarrierSetup.Working -> stringResource(R.string.voicemail_setup_working)
    CarrierSetup.NoAnswer -> stringResource(R.string.voicemail_setup_no_answer)
    is CarrierSetup.Failed -> {
        val reason = setup.reason?.let { stringResource(voicemailStatusTitle(it)) }
            ?: stringResource(R.string.settings_voicemail_visual_setup_failed)
        "$reason. " + stringResource(R.string.voicemail_setup_tab_hidden)
    }
}

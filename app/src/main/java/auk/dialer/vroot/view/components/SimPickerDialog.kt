package auk.dialer.vroot.view.components

import auk.dialer.vroot.controller.journal.Journal
import android.content.Context
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.controller.util.checkPhonePermission
import org.koin.compose.koinInject

/** The SIMs a call can go out on, in slot order. Empty without the phone permission. */
@Composable
fun rememberCallCapablePhoneAccounts(): List<PhoneAccountHandle> {
    val context = LocalContext.current
    return remember(context) {
        if (checkPhonePermission(context)) {
            try {
                (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).callCapablePhoneAccounts
            } catch (e: SecurityException) {
                Journal.failed(e) { "SIMs" }
                emptyList()
            }
        } else {
            emptyList()
        }
    }
}

/** What each of [accounts] is called on screen: the name given to it, else its carrier's label, else its slot. */
@Composable
fun rememberSimLabels(accounts: List<PhoneAccountHandle>): List<String> {
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    val settings by prefs.settingsChanged.collectAsState()
    val unknownSimLabel = stringResource(R.string.sim_picker_unknown_sim)
    val unknownSimSlotPattern = stringResource(R.string.sim_slot_unknown_label)
    return remember(accounts, settings, unknownSimLabel, unknownSimSlotPattern) {
        val names = SimBadges.callLines(context, prefs).associate { it.account to it.sim.name }
        accounts.mapIndexed { index, handle ->
            names[handle] ?: String.format(unknownSimSlotPattern, index + 1, unknownSimLabel)
        }
    }
}

/** What tells each of [accounts] apart beside its label: its number, else its description or its slot. */
@Composable
fun rememberSimDetails(accounts: List<PhoneAccountHandle>): List<String> {
    val context = LocalContext.current
    val slotPattern = stringResource(R.string.sim_slot_supporting)
    return remember(accounts, slotPattern) {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        accounts.mapIndexed { index, handle ->
            val account = telecomManager.getPhoneAccount(handle)
            account?.address?.schemeSpecificPart?.takeIf { it.isNotBlank() }
                ?: account?.shortDescription?.toString()?.takeIf { it.isNotBlank() }
                ?: String.format(slotPattern, index + 1)
        }
    }
}

@Composable
fun SimPickerDialog(
    onDismissRequest: () -> Unit,
    onSimSelected: (PhoneAccountHandle) -> Unit,
    selectedAccount: PhoneAccountHandle? = null
) {
    val phoneAccounts = rememberCallCapablePhoneAccounts()
    val simLabels = rememberSimLabels(phoneAccounts)
    val simDetails = rememberSimDetails(phoneAccounts)

    if (phoneAccounts.isEmpty()) {
        LaunchedEffect(Unit) { onDismissRequest() }
        return
    }

    AukSelectionDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.sim_picker_title),
        items = phoneAccounts,
        itemLabel = { handle -> simLabels[phoneAccounts.indexOf(handle)] },
        onItemSelected = onSimSelected,
        itemSupporting = { handle -> simDetails[phoneAccounts.indexOf(handle)] },
        icon = Icons.Outlined.SimCard,
        itemIcon = { Icons.Outlined.SimCard },
        isSelected = { handle -> selectedAccount != null && handle == selectedAccount }
    )
}

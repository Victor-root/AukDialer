package auk.dialer.vroot.view.components

import auk.dialer.vroot.controller.journal.contactKind
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.noted
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.*
import auk.dialer.vroot.modal.data.Contact
import org.koin.compose.koinInject
import auk.dialer.vroot.controller.util.favoriteNumberOf

class CallLauncher(
    private val onInitiate: (String, Contact?, PhoneAccountHandle?) -> Unit
) {
    /** Calls on [account] when one is given, whatever SIM the contact or the settings ask for. */
    fun dial(number: String, contact: Contact? = null, account: PhoneAccountHandle? = null) {
        onInitiate(number, contact, account)
    }
}

@Composable
fun rememberCallLauncher(): CallLauncher {
    val context = LocalContext.current
    val prefs = koinInject<PreferenceManager>()
    val mobileLabel = stringResource(R.string.label_mobile)
    val telecomManager = remember { context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager }

    var showSimPicker by remember { mutableStateOf(false) }
    var showNumberPicker by remember { mutableStateOf(false) }
    var pendingNumber by remember { mutableStateOf("") }
    var pendingContact by remember { mutableStateOf<Contact?>(null) }
    var pendingAccount by remember { mutableStateOf<PhoneAccountHandle?>(null) }

    val performFinalCall = { number: String, contactId: String?, account: PhoneAccountHandle? ->
        val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        if (account != null) {
            makeCall(context, number, account, contactId = contactId)
        } else if (hasPermission) {
            val accounts = runCatching { telecomManager.callCapablePhoneAccounts }.noted { "placing a call: listing the SIMs" }.getOrDefault(emptyList())
            
            val contactSim = contactSim(prefs, accounts, number, contactId)
            if (contactSim != null) {
                makeCall(context, number, contactSim, contactId = contactId)
            } else if (accounts.size > 1 && prefs.getInt("default_sim", 0) == 0) {
                Journal.note { "placing a call: asks which of ${accounts.size} SIMs" }
                pendingNumber = number
                showSimPicker = true
            } else {
                makeCall(context, number, contactId = contactId)
            }
        } else {
            makeCall(context, number, contactId = contactId)
        }
    }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.CALL_PHONE] == true) {
            performFinalCall(pendingNumber, pendingContact?.id, pendingAccount)
        } else {
            Journal.note { "placing a call: the permission was refused, nothing is dialed" }
        }
    }

    val initiateCall = { number: String, contact: Contact?, account: PhoneAccountHandle? ->
        pendingNumber = number
        pendingContact = contact
        pendingAccount = account
        Journal.note { "placing a call: to ${contactKind(contact)}" }

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            performFinalCall(number, contact?.id, account)
        } else {
            Journal.note { "placing a call: asks for the permission first" }
            callPermissionLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE))
        }
    }

    val callLauncher = remember {
        CallLauncher { number, contact, account ->
            if (number.isBlank() && contact != null) {
                if (contact.phoneNumbers.size > 1) {
                    val favNum = prefs.favoriteNumberOf(contact)
                    if (favNum != null) {
                        initiateCall(favNum, contact, account)
                    } else {
                        pendingContact = contact
                        pendingAccount = account
                        showNumberPicker = true
                    }
                } else if (contact.phoneNumbers.isNotEmpty()) {
                    initiateCall(contact.phoneNumbers.first(), contact, account)
                } else {
                    Journal.note { "placing a call: the contact has no number" }
                }
            } else if (number.isNotBlank()) {
                initiateCall(number, contact, account)
            } else {
                Journal.note { "placing a call: no number given" }
            }
        }
    }

    if (showNumberPicker && pendingContact != null) {
        val contact = pendingContact!!
        val lastUsed = prefs.getLastUsedNumber(contact.id)
        val privacy = LocalPrivacyMask.current

        AukSelectionDialog(
            onDismissRequest = { showNumberPicker = false },
            title = stringResource(R.string.select_number_title),
            items = contact.phoneNumbers,
            itemLabel = { privacy.number(it) },
            onItemSelected = { selectedNumber ->
                initiateCall(selectedNumber, contact, pendingAccount)
            },
            itemSupporting = { mobileLabel },
            icon = Icons.Default.Phone,
            itemIcon = { Icons.Default.Phone },
            isSelected = { areNumbersEqual(lastUsed, it) }
        )
    }

    if (showSimPicker) {
        SimPickerDialog(
            onDismissRequest = { showSimPicker = false },
            onSimSelected = { handle ->
                makeCall(context, pendingNumber, handle, contactId = pendingContact?.id)
                showSimPicker = false
            }
        )
    }

    return callLauncher
}

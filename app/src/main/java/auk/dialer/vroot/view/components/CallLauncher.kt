package auk.dialer.vroot.view.components

import auk.dialer.vroot.controller.journal.contactKind
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.noted
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
    private val onInitiate: (String, Contact?) -> Unit
) {
    fun dial(number: String, contact: Contact? = null) {
        onInitiate(number, contact)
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

    val performFinalCall = { number: String, contactId: String? ->
        val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            val accounts = runCatching { telecomManager.callCapablePhoneAccounts }.noted { "placing a call: listing the SIMs" }.getOrDefault(emptyList())
            
            val favSim = contactId?.let { prefs.getFavoriteSim(it) }
            val favNum = contactId?.let { prefs.getFavoriteNumber(it) }
            val preferredHandle = accounts.find { it.id == favSim }

            if (preferredHandle != null && areNumbersEqual(number, favNum)) {
                makeCall(context, number, preferredHandle, contactId = contactId)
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
            performFinalCall(pendingNumber, pendingContact?.id)
        } else {
            Journal.note { "placing a call: the permission was refused, nothing is dialed" }
        }
    }

    val initiateCall = { number: String, contact: Contact? ->
        pendingNumber = number
        pendingContact = contact
        Journal.note { "placing a call: to ${contactKind(contact)}" }

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            performFinalCall(number, contact?.id)
        } else {
            Journal.note { "placing a call: asks for the permission first" }
            callPermissionLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE))
        }
    }

    val callLauncher = remember {
        CallLauncher { number, contact ->
            if (number.isBlank() && contact != null) {
                if (contact.phoneNumbers.size > 1) {
                    val favNum = prefs.favoriteNumberOf(contact)
                    if (favNum != null) {
                        initiateCall(favNum, contact)
                    } else {
                        pendingContact = contact
                        showNumberPicker = true
                    }
                } else if (contact.phoneNumbers.isNotEmpty()) {
                    initiateCall(contact.phoneNumbers.first(), contact)
                } else {
                    Journal.note { "placing a call: the contact has no number" }
                }
            } else if (number.isNotBlank()) {
                initiateCall(number, contact)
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
                initiateCall(selectedNumber, contact)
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
                val contactId = pendingContact?.id ?: (pendingNumber.let { num ->
                   null
                })
                
                val favNum = contactId?.let { prefs.getFavoriteNumber(it) }
                if (contactId != null && areNumbersEqual(pendingNumber, favNum)) {
                    prefs.setFavoriteSim(contactId, handle.id)
                }
                
                makeCall(context, pendingNumber, handle, contactId = contactId)
                showSimPicker = false
            }
        )
    }

    return callLauncher
}

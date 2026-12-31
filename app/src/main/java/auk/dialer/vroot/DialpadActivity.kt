package auk.dialer.vroot

import android.content.Intent
import android.net.Uri
import com.ramcosta.composedestinations.generated.destinations.DialPadScreenDestination
import com.ramcosta.composedestinations.spec.Direction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** The dialpad opened by another app, empty or on a number, and by the call screen to add a call. */
class DialpadActivity : LoneScreenActivity() {
    override suspend fun ready(): Direction? {
        val dialpad = dialpadRequest(intent) ?: return null
        contacts.loadContacts()
        calls.fetchLogs()
        // The contacts the number matches show with it.
        if (intent.data != null) withTimeoutOrNull(EXTRAS_WAIT_MS) {
            contacts.isLoading.first { !it }
            if (contacts.allContacts.value.isNotEmpty()) contacts.searchableContacts.first { it.isNotEmpty() }
        }
        return dialpad
    }
}

/** The dialpad as [intent] asks for it, or null when it does not. */
fun dialpadRequest(intent: Intent): Direction? {
    val address = intent.data
    return when {
        address?.scheme == "tel" -> DialPadScreenDestination(initialNumber = address.number(), openedByOtherApp = true)
        address == null && intent.action == Intent.ACTION_DIAL -> DialPadScreenDestination(openedByOtherApp = true)
        else -> null
    }
}

fun Uri.number(): String = Uri.decode(schemeSpecificPart) ?: schemeSpecificPart

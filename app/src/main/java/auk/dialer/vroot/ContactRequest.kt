package auk.dialer.vroot

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import auk.dialer.vroot.controller.journal.Journal
import com.ramcosta.composedestinations.generated.destinations.ContactDetailsScreenDestination
import com.ramcosta.composedestinations.generated.destinations.ContactEditScreenDestination
import com.ramcosta.composedestinations.spec.Direction

/** The [screen] another app asks for, of the contact [contactId], or of a new one without. */
class ContactRequest(val screen: Direction, val contactId: String?)

/** What [intent] asks of a contact: to be seen, edited or created. Null when it asks for none. */
fun Context.contactRequest(intent: Intent): ContactRequest? = when (intent.action) {
    Intent.ACTION_VIEW -> contactId(intent)?.let { ContactRequest(ContactDetailsScreenDestination(contactId = it), it) }
    Intent.ACTION_EDIT -> contactId(intent)?.let { ContactRequest(ContactEditScreenDestination(contactId = it), it) }
    Intent.ACTION_INSERT -> ContactRequest(
        ContactEditScreenDestination(
            initialName = intent.getStringExtra(ContactsContract.Intents.Insert.NAME),
            initialPhone = intent.getStringExtra(ContactsContract.Intents.Insert.PHONE),
            initialEmail = intent.getStringExtra(ContactsContract.Intents.Insert.EMAIL)
        ),
        contactId = null
    )
    else -> null
}

private fun Context.contactId(intent: Intent): String? =
    intent.data?.takeIf { "contacts" in it.toString() }?.let(::contactIdOf) ?: intent.getStringExtra("contact_id")

/**
 * The contact a link from another app points to. Its last number is not always the contact's id:
 * a link to one of the contact's numbers or to one account's copy of the contact ends with the
 * id of that row instead, which belongs to some other contact. The contacts provider says which
 * contact the row belongs to.
 */
private fun Context.contactIdOf(uri: Uri): String? {
    if (uri.authority == ContactsContract.AUTHORITY) {
        val column = when (uri.pathSegments.firstOrNull()) {
            "raw_contacts", "data" -> ContactsContract.Data.CONTACT_ID
            else -> ContactsContract.Contacts._ID
        }
        try {
            contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getLong(0).toString()
            }
        } catch (e: Exception) {
            Journal.failed(e) { "app: opening a contact from another app" }
        }
    }
    return uri.lastPathSegment
}

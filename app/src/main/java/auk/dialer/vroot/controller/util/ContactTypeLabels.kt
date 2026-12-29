package auk.dialer.vroot.controller.util

import auk.dialer.vroot.controller.journal.Journal
import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Event as EventIcon
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone as PhoneIcon
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.Contact

object ContactTypeLabels {

    data class TypeOption(val type: Int, val labelResFallback: String)

    val phoneTypeOptions: List<Int> = listOf(
        Phone.TYPE_MOBILE,
        Phone.TYPE_HOME,
        Phone.TYPE_WORK,
        Phone.TYPE_MAIN,
        Phone.TYPE_OTHER
    )

    val emailTypeOptions: List<Int> = listOf(
        Email.TYPE_HOME,
        Email.TYPE_WORK,
        Email.TYPE_OTHER
    )

    val addressTypeOptions: List<Int> = listOf(
        StructuredPostal.TYPE_HOME,
        StructuredPostal.TYPE_WORK,
        StructuredPostal.TYPE_OTHER
    )

    val eventTypeOptions: List<Int> = listOf(
        Event.TYPE_BIRTHDAY,
        Event.TYPE_ANNIVERSARY,
        Event.TYPE_OTHER
    )

    /** A date's kind in the app's own words; a custom one goes by the label it was given. */
    fun eventTypeLabel(context: Context, type: Int, label: String?): String = when (type) {
        Event.TYPE_BIRTHDAY -> context.getString(R.string.contact_event_birthday)
        Event.TYPE_ANNIVERSARY -> context.getString(R.string.contact_event_anniversary)
        Event.TYPE_CUSTOM -> label?.takeIf { it.isNotBlank() } ?: context.getString(R.string.contact_event_generic)
        else -> context.getString(R.string.contact_event_other)
    }

    fun eventTypeIcon(type: Int): ImageVector = when (type) {
        Event.TYPE_BIRTHDAY -> Icons.Default.Cake
        Event.TYPE_ANNIVERSARY -> Icons.Default.Favorite
        else -> Icons.Default.EventIcon
    }

    fun phoneTypeLabel(context: Context, type: Int, label: String?): String {
        return try {
            Phone.getTypeLabel(context.resources, type, label).toString()
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
            label ?: ""
        }
    }

    /** The kind [contact] gives [number], "" when it is not known. */
    fun phoneTypeLabel(context: Context, contact: Contact, number: String): String =
        contact.phones.firstOrNull { areNumbersEqual(it.number, number) }?.let { phoneTypeLabel(context, it.type, it.label) }.orEmpty()

    fun emailTypeLabel(context: Context, type: Int, label: String?): String {
        return try {
            Email.getTypeLabel(context.resources, type, label).toString()
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
            label ?: ""
        }
    }

    fun addressTypeLabel(context: Context, type: Int, label: String?): String {
        return try {
            StructuredPostal.getTypeLabel(context.resources, type, label).toString()
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
            label ?: ""
        }
    }

    fun phoneTypeIcon(type: Int): ImageVector = when (type) {
        Phone.TYPE_MOBILE -> Icons.Default.Smartphone
        Phone.TYPE_HOME -> Icons.Default.Home
        Phone.TYPE_WORK -> Icons.Default.Work
        Phone.TYPE_MAIN -> Icons.Default.Star
        else -> Icons.Default.PhoneIcon
    }

    fun emailTypeIcon(type: Int): ImageVector = when (type) {
        Email.TYPE_HOME -> Icons.Default.Home
        Email.TYPE_WORK -> Icons.Default.Work
        else -> Icons.Default.Email
    }

    fun addressTypeIcon(type: Int): ImageVector = when (type) {
        StructuredPostal.TYPE_HOME -> Icons.Default.Home
        StructuredPostal.TYPE_WORK -> Icons.Default.Work
        else -> Icons.Default.LocationOn
    }
}

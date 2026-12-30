package auk.dialer.vroot.view.screen

import android.accounts.Account
import androidx.compose.runtime.saveable.Saver
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the contact form holds. Phones, emails and addresses have one empty field at least, to type
 * the first entry into.
 */
@Serializable
data class ContactForm(
    val givenName: String = "",
    val familyName: String = "",
    val nickname: String = "",
    val company: String = "",
    val notes: String = "",
    val photoUri: String? = null,
    val accountName: String? = null,
    val accountType: String? = null,
    val isPrivate: Boolean = false,
    val phones: List<PhoneNumberEntry> = listOf(PhoneNumberEntry("")),
    val emails: List<EmailEntry> = listOf(EmailEntry("")),
    val addresses: List<AddressEntry> = listOf(AddressEntry("")),
    val events: List<ContactEvent> = emptyList()
) {
    val displayName: String get() = "${givenName.trim()} ${familyName.trim()}".trim()

    val hasNumber: Boolean get() = phones.any { it.number.isNotBlank() }

    /** Null for the phone's own storage, or a private contact. */
    val account: Account? get() = accountOf(accountName, accountType)

    fun savedIn(account: Account?, isPrivate: Boolean = false): ContactForm =
        copy(accountName = account?.name, accountType = account?.type, isPrivate = isPrivate)

    /** The contact to save, what the form does not edit carried over from [loaded], or saving would wipe it. */
    fun toContact(id: String, loaded: Contact?): Contact {
        val savedPhones = phones.filter { it.number.isNotBlank() }
        val savedEmails = emails.filter { it.address.isNotBlank() }
        val savedAddresses = addresses.filter { it.address.isNotBlank() }
        return Contact(
            id = id,
            name = displayName,
            givenName = givenName.trim().ifBlank { null },
            familyName = familyName.trim().ifBlank { null },
            nickname = nickname.ifBlank { null },
            company = company.trim().ifBlank { null },
            phoneNumbers = savedPhones.map { it.number },
            emails = savedEmails.map { it.address },
            phones = savedPhones,
            emailEntries = savedEmails,
            addresses = savedAddresses.map { it.address },
            addressEntries = savedAddresses,
            photoUri = photoUri,
            accountName = accountName,
            accountType = accountType,
            isPrivate = isPrivate,
            notes = notes.ifBlank { null },
            events = events,
            isFavorite = loaded?.isFavorite ?: false,
            customRingtone = loaded?.customRingtone,
            isHidden = loaded?.isHidden ?: false
        )
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Keeps what is typed when the phone is turned, or the app closed behind another. */
        val Saver: Saver<ContactForm, String> = Saver(
            save = { json.encodeToString(serializer(), it) },
            restore = { json.decodeFromString(serializer(), it) }
        )

        fun of(contact: Contact): ContactForm {
            val blank = ContactForm()
            // Split from the display name if the contact has no other.
            val (given, family) = if (!contact.givenName.isNullOrBlank() || !contact.familyName.isNullOrBlank()) {
                (contact.givenName ?: "") to (contact.familyName ?: "")
            } else {
                splitDisplayName(contact.name)
            }
            return ContactForm(
                givenName = given,
                familyName = family,
                nickname = contact.nickname ?: "",
                company = contact.company ?: "",
                notes = contact.notes ?: "",
                photoUri = contact.photoUri,
                phones = contact.phones.ifEmpty { contact.phoneNumbers.map { PhoneNumberEntry(it) } }.ifEmpty { blank.phones },
                emails = contact.emailEntries.ifEmpty { contact.emails.map { EmailEntry(it) } }.ifEmpty { blank.emails },
                addresses = contact.addressEntries.ifEmpty { contact.addresses.map { AddressEntry(it) } }.ifEmpty { blank.addresses },
                events = contact.events
            ).savedIn(contact.account().takeUnless { contact.isPrivate }, contact.isPrivate)
        }
    }
}

fun Contact.account(): Account? = accountOf(accountName, accountType)

private fun accountOf(name: String?, type: String?): Account? = if (name != null && type != null) Account(name, type) else null

fun splitDisplayName(full: String): Pair<String, String> {
    val trimmed = full.trim()
    if (trimmed.isEmpty()) return "" to ""
    val parts = trimmed.split(Regex("\\s+"))
    return if (parts.size == 1) {
        parts[0] to ""
    } else {
        parts.first() to parts.drop(1).joinToString(" ")
    }
}

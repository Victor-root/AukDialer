package auk.dialer.vroot.controller.util

import android.provider.ContactsContract.CommonDataKinds.Event
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry

/**
 * Writes contacts as vCard 3.0, the counterpart of [VCardReader]: every card carries the structured
 * name (N) the format requires besides the display name, and text is escaped, so a name holding a
 * comma or a semicolon reads back the same in other apps.
 */
object VCardWriter {

    fun cards(contacts: List<Contact>): String = buildString {
        contacts.forEach { contact ->
            append(
                card(
                    contact.name, contact.givenName, contact.familyName,
                    phones = contact.phones.ifEmpty { contact.phoneNumbers.map { PhoneNumberEntry(it) } },
                    emails = contact.emailEntries.ifEmpty { contact.emails.map { EmailEntry(it) } },
                    nickname = contact.nickname, company = contact.company, notes = contact.notes,
                    addresses = contact.addressEntries.ifEmpty { contact.addresses.map { AddressEntry(it) } },
                    events = contact.events
                )
            )
        }
    }

    fun card(
        name: String,
        givenName: String?,
        familyName: String?,
        phones: List<PhoneNumberEntry>,
        emails: List<EmailEntry>,
        nickname: String? = null,
        company: String? = null,
        notes: String? = null,
        addresses: List<AddressEntry> = emptyList(),
        events: List<ContactEvent> = emptyList()
    ): String = buildString {
        line("BEGIN:VCARD")
        line("VERSION:3.0")
        // Family;Given;Additional;Prefix;Suffix. A name never split into parts goes in as given name.
        val given = givenName?.takeIf { it.isNotBlank() } ?: name.takeIf { familyName.isNullOrBlank() }
        line("N:${escape(familyName.orEmpty())};${escape(given.orEmpty())};;;")
        line("FN:${escape(name)}")
        nickname?.takeIf { it.isNotBlank() }?.let { line("NICKNAME:${escape(it)}") }
        company?.takeIf { it.isNotBlank() }?.let { line("ORG:${escape(it)}") }
        phones.filter { it.number.isNotBlank() }.forEach { line("TEL${typeOf(it.type, VCardKinds.phones)}:${escape(it.number)}") }
        emails.filter { it.address.isNotBlank() }.forEach { line("EMAIL;TYPE=INTERNET${typeOf(it.type, VCardKinds.emails)}:${escape(it.address)}") }
        // The address is kept whole as one line, the street part: it is stored that way on the phone.
        addresses.filter { it.address.isNotBlank() }.forEach { entry ->
            line("ADR${typeOf(entry.type, VCardKinds.addresses)}:;;${escape(entry.address)};;;;")
        }
        // vCard 3.0 only names the birthday; the wedding anniversary goes the way Apple and Evolution write it.
        events.forEach { event ->
            val day = EventDates.parse(event.date) ?: return@forEach
            when (event.type) {
                Event.TYPE_BIRTHDAY -> line("BDAY:${EventDates.store(day)}")
                Event.TYPE_ANNIVERSARY -> line("X-ANNIVERSARY:${EventDates.store(day)}")
            }
        }
        notes?.takeIf { it.isNotBlank() }?.let { line("NOTE:${escape(it)}") }
        line("END:VCARD")
    }

    private fun typeOf(kind: Int, kinds: Map<String, Int>): String =
        kinds.entries.firstOrNull { it.value == kind }?.let { ";TYPE=${it.key}" }.orEmpty()

    private fun StringBuilder.line(text: String) {
        append(text).append("\r\n")
    }

    private fun escape(value: String): String = value
        .replace("\\", "\\\\")
        .replace(",", "\\,")
        .replace(";", "\\;")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
}

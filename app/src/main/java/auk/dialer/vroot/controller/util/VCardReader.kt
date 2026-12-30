package auk.dialer.vroot.controller.util

import auk.dialer.vroot.controller.journal.noted
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** What a card calls each kind of number, e-mail and address, the first of a kind being the one written. */
internal object VCardKinds {
    val phones = linkedMapOf(
        "CELL" to Phone.TYPE_MOBILE, "HOME" to Phone.TYPE_HOME, "WORK" to Phone.TYPE_WORK, "MAIN" to Phone.TYPE_MAIN, "VOICE" to Phone.TYPE_OTHER
    )
    val emails = linkedMapOf("HOME" to Email.TYPE_HOME, "WORK" to Email.TYPE_WORK)
    val addresses = linkedMapOf("HOME" to StructuredPostal.TYPE_HOME, "WORK" to StructuredPostal.TYPE_WORK)
}

/** Name, nickname, company, numbers, e-mails, addresses, dates and notes of one card, the parts the imports keep. */
data class VCardEntry(
    val name: String,
    val phones: List<PhoneNumberEntry>,
    val emailEntries: List<EmailEntry>,
    val nickname: String? = null,
    val company: String? = null,
    val notes: String? = null,
    val addresses: List<AddressEntry> = emptyList(),
    val events: List<ContactEvent> = emptyList()
) {
    val phoneNumbers: List<String> get() = phones.map { it.number }
    val emails: List<String> get() = emailEntries.map { it.address }

    /** A card without a name goes by its first number. */
    val shownName: String get() = name.ifBlank { phoneNumbers.first() }

    /**
     * Whether one of [contacts] is this card's already: the same name and one of the same numbers or,
     * for a card without any number, the same e-mails and no number either.
     */
    fun isAmong(contacts: List<Contact>): Boolean = contacts.any { contact ->
        contact.name.equals(shownName, ignoreCase = true) && if (phoneNumbers.isEmpty()) {
            contact.phoneNumbers.isEmpty() && contact.emails.toSet() == emails.toSet()
        } else {
            phoneNumbers.any { number -> contact.phoneNumbers.any { areNumbersEqual(it, number) } }
        }
    }

    fun toContact(isPrivate: Boolean = false) = Contact(
        id = "0",
        name = shownName,
        phoneNumbers = phoneNumbers,
        emails = emails,
        phones = phones,
        emailEntries = emailEntries,
        nickname = nickname,
        company = company,
        notes = notes,
        addresses = addresses.map { it.address },
        addressEntries = addresses,
        events = events,
        isPrivate = isPrivate
    )
}

/**
 * Reads the vCard files phones actually export, not only the plain form the app writes itself.
 * Samsung and older Android phones write vCard 2.1, where accented text is quoted-printable
 * ("FN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:H=C3=A9l=C3=A8ne") and may be split over lines
 * ending in "=". iPhones write vCard 3.0, with grouped properties ("item1.TEL;type=CELL:...") and
 * long lines folded onto lines starting with a space.
 */
object VCardReader {

    fun parse(text: String): List<VCardEntry> {
        val entries = mutableListOf<VCardEntry>()
        var inCard = false
        var fullName = ""
        var structuredName = ""
        var nickname = ""
        var company = ""
        var notes = ""
        val numbers = mutableListOf<PhoneNumberEntry>()
        val emails = mutableListOf<EmailEntry>()
        val addresses = mutableListOf<AddressEntry>()
        val events = mutableListOf<ContactEvent>()

        for (line in unfold(text)) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val head = line.substring(0, colon)
            val rawValue = line.substring(colon + 1)
            val parts = head.split(';')
            val property = parts[0].substringAfterLast('.').trim().uppercase()
            val params = parts.drop(1).map { it.trim().uppercase() }

            when (property) {
                "BEGIN" -> if (rawValue.trim().equals("VCARD", ignoreCase = true)) {
                    inCard = true
                    fullName = ""
                    structuredName = ""
                    nickname = ""
                    company = ""
                    notes = ""
                    numbers.clear()
                    emails.clear()
                    addresses.clear()
                    events.clear()
                }
                "END" -> if (inCard && rawValue.trim().equals("VCARD", ignoreCase = true)) {
                    inCard = false
                    val name = fullName.ifBlank { structuredName }
                    if (name.isNotBlank() || numbers.isNotEmpty()) {
                        entries += VCardEntry(
                            name.trim(),
                            numbers.toList(),
                            emails.toList(),
                            nickname = nickname.trim().ifBlank { null },
                            company = company.trim().ifBlank { null },
                            notes = notes.trim().ifBlank { null },
                            addresses = addresses.toList(),
                            events = events.toList()
                        )
                    }
                }
                "FN" -> if (inCard) fullName = unescape(decode(rawValue, params))
                "N" -> if (inCard) structuredName = nameFromParts(decode(rawValue, params))
                "NICKNAME" -> if (inCard) nickname = unescape(decode(rawValue, params))
                // Company;Department;...: the company is the first part.
                "ORG" -> if (inCard) company = splitUnescaped(decode(rawValue, params)).firstOrNull()?.let(::unescape).orEmpty()
                "TEL" -> if (inCard) {
                    val number = unescape(decode(rawValue, params)).removePrefix("tel:").trim()
                    if (number.isNotEmpty()) numbers += PhoneNumberEntry(number, kindOf(params, VCardKinds.phones, Phone.TYPE_MOBILE))
                }
                "EMAIL" -> if (inCard) {
                    val email = unescape(decode(rawValue, params)).trim()
                    if (email.isNotEmpty()) emails += EmailEntry(email, kindOf(params, VCardKinds.emails, Email.TYPE_HOME))
                }
                "ADR" -> if (inCard) {
                    val address = addressFromParts(decode(rawValue, params))
                    if (address.isNotEmpty()) addresses += AddressEntry(address, kindOf(params, VCardKinds.addresses, StructuredPostal.TYPE_OTHER))
                }
                "NOTE" -> if (inCard) notes = unescape(decode(rawValue, params))
                "BDAY" -> if (inCard) eventOf(Event.TYPE_BIRTHDAY, rawValue)?.let(events::add)
                "ANNIVERSARY", "X-ANNIVERSARY" -> if (inCard) eventOf(Event.TYPE_ANNIVERSARY, rawValue)?.let(events::add)
            }
        }
        return entries
    }

    /**
     * Joins folded lines: a line starting with a space or tab continues the previous one, and in
     * quoted-printable text a line ending in "=" goes on on the next.
     */
    private fun unfold(text: String): List<String> {
        val lines = mutableListOf<String>()
        val pending = StringBuilder()
        var softBreak = false
        for (raw in text.split("\r\n", "\n", "\r")) {
            when {
                softBreak -> pending.append(raw)
                (raw.startsWith(" ") || raw.startsWith("\t")) && lines.isNotEmpty() && pending.isEmpty() ->
                    lines[lines.lastIndex] = lines.last() + raw.substring(1)
                else -> pending.append(raw)
            }
            softBreak = pending.contains("QUOTED-PRINTABLE", ignoreCase = true) && pending.endsWith("=")
            if (softBreak) {
                pending.setLength(pending.length - 1)
            } else if (pending.isNotEmpty()) {
                lines += pending.toString()
                pending.setLength(0)
            }
        }
        if (pending.isNotEmpty()) lines += pending.toString()
        return lines
    }

    private fun decode(value: String, params: List<String>): String {
        val quotedPrintable = params.any { it == "ENCODING=QUOTED-PRINTABLE" || it == "QUOTED-PRINTABLE" }
        if (!quotedPrintable) return value
        val charsetName = params.firstOrNull { it.startsWith("CHARSET=") }?.substringAfter('=') ?: "UTF-8"
        val charset = runCatching { Charset.forName(charsetName) }.noted { "contact file" }.getOrDefault(Charsets.UTF_8)
        val bytes = ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '=' && i + 2 <= value.lastIndex) {
                val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    bytes.write(hex)
                    i += 3
                    continue
                }
            }
            bytes.write(c.toString().toByteArray(charset))
            i++
        }
        return String(bytes.toByteArray(), charset)
    }

    /** "PO box;Extended;Street;City;Region;Postal code;Country" as one address: "Street, 75001 Paris, France". */
    private fun addressFromParts(value: String): String {
        val fields = splitUnescaped(value).map { unescape(it).trim() }
        fun field(index: Int) = fields.getOrElse(index) { "" }
        val cityLine = listOf(field(5), field(3)).filter { it.isNotEmpty() }.joinToString(" ")
        return listOf(field(0), field(1), field(2), cityLine, field(4), field(6))
            .filter { it.isNotEmpty() }
            .joinToString(", ")
    }

    /** TYPE=HOME, TYPE=WORK, also written "TYPE=home,pref" or the bare "HOME" of vCard 2.1; [unsaid] when there is none. */
    private fun kindOf(params: List<String>, kinds: Map<String, Int>, unsaid: Int): Int {
        val types = params.flatMap { it.removePrefix("TYPE=").split(',') }
        return kinds.entries.firstOrNull { it.key in types }?.value ?: unsaid
    }

    /** A date in any of the forms phones write ("1990-03-12", "19900312", "--0312"), stored the standard way. */
    private fun eventOf(type: Int, value: String): ContactEvent? {
        val day = EventDates.parse(value) ?: return null
        return ContactEvent(type = type, label = null, date = EventDates.store(day))
    }

    /** "Family;Given;Middle;Prefix;Suffix" as it reads: "Prefix Given Middle Family Suffix". */
    private fun nameFromParts(value: String): String {
        val fields = splitUnescaped(value).map { unescape(it).trim() }
        val family = fields.getOrElse(0) { "" }
        val given = fields.getOrElse(1) { "" }
        val middle = fields.getOrElse(2) { "" }
        val prefix = fields.getOrElse(3) { "" }
        val suffix = fields.getOrElse(4) { "" }
        return listOf(prefix, given, middle, family, suffix).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun splitUnescaped(value: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                current.append(c).append(value[i + 1])
                i += 2
                continue
            }
            if (c == ';') {
                fields += current.toString()
                current.setLength(0)
            } else {
                current.append(c)
            }
            i++
        }
        fields += current.toString()
        return fields
    }

    private fun unescape(value: String): String = ESCAPED.replace(value) { match ->
        val escaped = match.groupValues[1]
        if (escaped.equals("n", ignoreCase = true)) "\n" else escaped
    }

    private val ESCAPED = Regex("""\\([nN,;\\])""")
}

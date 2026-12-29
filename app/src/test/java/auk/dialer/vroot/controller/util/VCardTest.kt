package auk.dialer.vroot.controller.util

import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VCardTest {
    private fun read(vararg lines: String) = VCardReader.parse((listOf("BEGIN:VCARD") + lines + "END:VCARD").joinToString("\r\n"))
    private fun readOne(vararg lines: String) = read(*lines).single()

    @Test
    fun aContactReadsBackAsItWasWritten() {
        val contact = Contact(
            id = "1", name = "Hélène Martin", givenName = "Hélène", familyName = "Martin", nickname = "Léna", company = "Acme; Cie, SA",
            phoneNumbers = listOf("+33612345678", "0476000001"), emails = listOf("helene@example.org"),
            addressEntries = listOf(
                AddressEntry("1 rue de l'Exemple, 75001 Paris", StructuredPostal.TYPE_HOME),
                AddressEntry("2 avenue Test", StructuredPostal.TYPE_WORK),
                AddressEntry("Ailleurs\nau fond", StructuredPostal.TYPE_OTHER)
            ),
            events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "1990-03-12"), ContactEvent(Event.TYPE_ANNIVERSARY, null, "--06-21"))
        )
        val read = VCardReader.parse(VCardWriter.cards(listOf(contact))).single()
        assertEquals(contact.name, read.name)
        assertEquals(contact.nickname, read.nickname)
        assertEquals(contact.company, read.company)
        assertEquals(contact.phoneNumbers, read.phoneNumbers)
        assertEquals(contact.emails, read.emails)
        assertEquals(contact.addressEntries, read.addresses)
        assertEquals(contact.events, read.events)
    }

    @Test
    fun theKindsOfNumbersAndEmailsAndTheNotesAreKept() {
        val phones = listOf(Phone.TYPE_WORK, Phone.TYPE_HOME, Phone.TYPE_MOBILE, Phone.TYPE_MAIN, Phone.TYPE_OTHER).mapIndexed { index, type -> PhoneNumberEntry("047600000$index", type) }
        val emails = listOf(EmailEntry("w@example.org", Email.TYPE_WORK), EmailEntry("h@example.org", Email.TYPE_HOME))
        val contact = Contact(id = "1", name = "Alice", phones = phones, emailEntries = emails, notes = "Porte 3;\ncode 12")
        val read = VCardReader.parse(VCardWriter.cards(listOf(contact))).single().toContact()
        assertEquals(phones, read.phones)
        assertEquals(phones.map { it.number }, read.phoneNumbers)
        assertEquals(emails, read.emailEntries)
        assertEquals(contact.notes, read.notes)
        // As an iPhone, then an older Samsung, write them.
        assertEquals(listOf(Phone.TYPE_MOBILE, Phone.TYPE_WORK), readOne("item1.TEL;type=CELL;type=VOICE;type=pref:1", "TEL;WORK;VOICE:2").phones.map { it.type })
    }

    @Test
    fun severalContactsStayApart() {
        val contacts = listOf(
            Contact(id = "1", name = "Alice", phoneNumbers = listOf("1"), emails = listOf("a@example.org"), nickname = "Al", company = "A", addresses = listOf("Ici")),
            Contact(id = "2", name = "Bob")
        )
        val (alice, bob) = VCardReader.parse(VCardWriter.cards(contacts))
        assertEquals(listOf(AddressEntry("Ici", StructuredPostal.TYPE_HOME)), alice.addresses)
        assertEquals(VCardEntry("Bob", emptyList(), emptyList()), bob)
    }

    @Test
    fun aCardHasTheLinesTheStandardWants() {
        val card = VCardWriter.card("Alice Durand", null, null, listOf("0612345678", " ").map { PhoneNumberEntry(it) }, listOf("", "a@example.org").map { EmailEntry(it) })
        assertEquals(
            "BEGIN:VCARD\r\nVERSION:3.0\r\nN:;Alice Durand;;;\r\nFN:Alice Durand\r\nTEL;TYPE=CELL:0612345678\r\nEMAIL;TYPE=INTERNET;TYPE=HOME:a@example.org\r\nEND:VCARD\r\n",
            card
        )
        assertTrue(VCardWriter.card("Alice Durand", "Alice", "Durand", emptyList(), emptyList()).contains("N:Durand;Alice;;;\r\n"))
        assertTrue(VCardWriter.card("Durand", null, "Durand", emptyList(), emptyList()).contains("N:Durand;;;;\r\n"))
        assertTrue(VCardWriter.card("Alice", " ", "", emptyList(), emptyList()).contains("N:;Alice;;;\r\n"))
    }

    @Test
    fun blankPartsAndUnreadableDatesAreLeftOut() {
        val card = VCardWriter.card(
            "Alice", null, null, emptyList(), emptyList(), nickname = " ", company = "",
            addresses = listOf(AddressEntry(" ")),
            events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "bientôt"), ContactEvent(Event.TYPE_OTHER, null, "1990-03-12"))
        )
        assertEquals("BEGIN:VCARD\r\nVERSION:3.0\r\nN:;Alice;;;\r\nFN:Alice\r\nEND:VCARD\r\n", card)
    }

    @Test
    fun anOldSamsungCardIsRead() {
        val card = readOne(
            "VERSION:2.1",
            "N;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:Dupr=C3=A9;H=C3=A9l=C3=A8ne;;;",
            "FN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:H=C3=A9l=C3=A8ne Du=",
            "pr=C3=A9",
            "TEL;CELL;PREF:06 12 34 56 78",
            "EMAIL;HOME:helene@example.org"
        )
        assertEquals("Hélène Dupré", card.name)
        assertEquals(listOf("06 12 34 56 78"), card.phoneNumbers)
        assertEquals(listOf("helene@example.org"), card.emails)
    }

    @Test
    fun quotedTextFollowsItsCharsetAndKeepsAStrayEqualSign() {
        assertEquals("Hélène", readOne("FN;CHARSET=ISO-8859-1;QUOTED-PRINTABLE:H=E9l=E8ne").name)
        assertEquals("Hélène", readOne("FN;CHARSET=NOSUCH;ENCODING=QUOTED-PRINTABLE:H=C3=A9l=C3=A8ne").name)
        assertEquals("a=zz é b=4", readOne("FN;ENCODING=QUOTED-PRINTABLE:a=zz é b=4").name)
        assertEquals("not quoted: H=C3", readOne("FN:not quoted: H=C3").name)
    }

    @Test
    fun anIphoneCardIsRead() {
        val card = readOne(
            "VERSION:3.0",
            "N:Durand;Alice;Marie;Dr;Jr",
            "ORG:Acme\\; Cie;Achats;",
            "NICKNAME:Lili",
            "item1.TEL;type=CELL;type=pref:tel:+33612345678",
            "item1.X-ABLabel:_\$!<Mobile>!\$_",
            "item2.ADR;type=HOME,pref:;;1 rue de l'Exemple;Paris;;75001;France",
            "BDAY;value=date:1990-03-12",
            "X-ANNIVERSARY:--0621",
            "NOTE:une très longue ligne",
            "  repliée"
        )
        assertEquals("Dr Alice Marie Durand Jr", card.name)
        assertEquals("Acme; Cie", card.company)
        assertEquals("Lili", card.nickname)
        assertEquals(listOf("+33612345678"), card.phoneNumbers)
        assertEquals(listOf(AddressEntry("1 rue de l'Exemple, 75001 Paris, France", StructuredPostal.TYPE_HOME)), card.addresses)
        assertEquals(listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "1990-03-12"), ContactEvent(Event.TYPE_ANNIVERSARY, null, "--06-21")), card.events)
    }

    @Test
    fun anAddressKeepsAllItsPartsInOrder() {
        fun address(value: String, params: String = "") = readOne("FN:A", "ADR$params:$value").addresses.single()
        assertEquals(AddressEntry("BP 1, Bât. B, 1 rue, 75001 Paris, IDF, France", StructuredPostal.TYPE_OTHER), address("BP 1;Bât. B;1 rue;Paris;IDF;75001;France"))
        assertEquals("Paris", address(";;;Paris;;;").address)
        assertEquals(StructuredPostal.TYPE_WORK, address(";;1 rue;;;;", ";TYPE=work").type)
        assertEquals(StructuredPostal.TYPE_HOME, address(";;1 rue;;;;", ";HOME").type)
        assertTrue(readOne("FN:A", "ADR:;;;;;;").addresses.isEmpty())
    }

    @Test
    fun foldedLinesAreJoined() {
        assertEquals("Alice Durand", readOne("FN:Alice Du", " rand").name)
        assertEquals("Alice Durand", readOne("FN:Alice Du", "\trand").name)
        assertEquals("+33612345678", VCardReader.parse("BEGIN:VCARD\nTEL:+336123\n 45678\nEND:VCARD").single().phoneNumbers.single())
        assertEquals("Alice", VCardReader.parse("BEGIN:VCARD\rFN:Alice\rEND:VCARD").single().name)
    }

    @Test
    fun aSoftBreakAtTheEndOfTheFileKeepsWhatWasRead() {
        assertTrue(VCardReader.parse("BEGIN:VCARD\nFN;QUOTED-PRINTABLE:Al=").isEmpty())
    }

    @Test
    fun theFullNameWinsOverItsParts() {
        assertEquals("Alice D.", readOne("N:Durand;Alice;;;", "FN:Alice D.").name)
        assertEquals("Alice Durand", readOne("N:Durand;Alice;;;", "FN:").name)
    }

    @Test
    fun escapedTextIsRestored() {
        assertEquals("Durand, Alice; née X", readOne("FN:Durand\\, Alice\\; née X").name)
        assertEquals("a\nb\nc", readOne("FN:A", "NICKNAME:a\\nb\\Nc").nickname)
    }

    @Test
    fun aCardWithNeitherNameNorNumberIsNoContact() {
        assertTrue(read("EMAIL:a@example.org").isEmpty())
        assertEquals(listOf(""), read("TEL:0612345678").map { it.name })
        assertTrue(read("FN: ", "TEL: ").isEmpty())
    }

    @Test
    fun whatIsOutsideACardOrMalformedIsIgnored() {
        assertTrue(VCardReader.parse("").isEmpty())
        assertTrue(VCardReader.parse("FN:Alice\nTEL:0612345678\nEND:VCARD").isEmpty())
        val card = VCardReader.parse("BEGIN:VCARD\nno colon here\n:nothing\nFN:Alice\nEMAIL: \nEND:VCALENDAR\nTEL:1\nEND:vcard\nTEL:2").single()
        assertEquals(VCardEntry("Alice", listOf(PhoneNumberEntry("1")), emptyList()), card)
        assertNull(card.company)
    }

    @Test
    fun nothingOfACardGoesIntoTheNext() {
        val cards = read(
            "FN:Alice", "N:D;A", "NICKNAME:Al", "ORG:Acme", "TEL:1", "EMAIL:a@example.org", "ADR:;;1 rue;;;;", "BDAY:1990-03-12", "END:VCARD",
            "BEGIN:VCARD", "TEL:2"
        )
        assertEquals(VCardEntry("", listOf(PhoneNumberEntry("2")), emptyList()), cards[1])
        assertEquals(2, cards.size)
    }

    @Test
    fun anUnreadableDateIsLeftOut() {
        assertTrue(readOne("FN:Alice", "BDAY:bientôt", "ANNIVERSARY:1990-02-30").events.isEmpty())
    }
}

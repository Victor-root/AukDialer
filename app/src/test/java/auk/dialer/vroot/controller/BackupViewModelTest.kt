package auk.dialer.vroot.controller

import android.content.ContentValues
import android.net.Uri
import android.provider.CallLog.Calls
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.ICallLogRepository
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class BackupViewModelTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var backup: BackupViewModel
    private lateinit var contacts: IContactsRepository
    private lateinit var calls: ICallLogRepository
    private val file = File(app.cacheDir, "backup")
    private val address = Uri.fromFile(file)

    @Before
    fun setUp() {
        backup = auk.get()
        contacts = auk.get()
        calls = auk.get()
        file.createNewFile()
    }

    /** What the screen says once [action] is over. */
    private fun told(action: () -> Unit): String {
        backup.clearStatus()
        assertNull(backup.status.value)
        action()
        auk.waitUntil("the end of the backup") { backup.status.value != null }
        return backup.status.value!!
    }

    private fun log(number: String, date: Long, type: Int = Calls.INCOMING_TYPE) {
        app.contentResolver.insert(Calls.CONTENT_URI, ContentValues().apply {
            put(Calls.NUMBER, number); put(Calls.DATE, date); put(Calls.TYPE, type); put(Calls.DURATION, 30)
        })
    }

    @Test
    fun thePhonesContactsGoToAFileAndComeBackWhole() {
        contacts.saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), emails = listOf("a@example.org"), nickname = "Lili", company = "Acme", addresses = listOf("1 rue")))
        contacts.saveContact(Contact(id = "", name = "Bob", emails = listOf("b@example.org")))
        contacts.saveContact(Contact(id = "", name = "Secret", phoneNumbers = listOf("1"), isPrivate = true))
        val before = contacts.getDeviceContactsWithDetails()
        assertEquals("Contacts exportés avec succès", told { backup.exportContacts(app, address) })
        assertFalse("a private contact never goes to the file", "Secret" in file.readText())

        contacts.deleteContacts(before.map { it.id })
        assertEquals(app.getString(R.string.backup_contacts_import_success), told { backup.importContacts(app, address) })
        val after = contacts.getDeviceContactsWithDetails()
        assertEquals(before.map { it.copy(id = "") }, after.map { it.copy(id = "") })
    }

    @Test
    fun aContactAlreadyThereIsNotAddedAgain() {
        contacts.saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("+33612345678")))
        file.writeText(
            """
            BEGIN:VCARD
            FN:ALICE
            TEL:0612345678
            END:VCARD
            BEGIN:VCARD
            FN:Alice
            TEL:0700000000
            END:VCARD
            BEGIN:VCARD
            FN:Autre
            TEL:0612345678
            END:VCARD
            BEGIN:VCARD
            TEL:0711111111
            END:VCARD
            """.trimIndent()
        )
        told { backup.importContacts(app, address) }
        assertEquals(listOf("0711111111", "Alice", "Alice", "Autre"), contacts.getDeviceContactsWithDetails().map { it.name })
    }

    @Test
    fun theCallHistoryGoesToAFileAndComesBackOnce() {
        log("0612345678", 100, Calls.MISSED_TYPE)
        log("0700000000", 200, Calls.OUTGOING_TYPE)
        val before = calls.getCalls().map { it.copy(id = 0, ids = emptyList()) }
        assertEquals(app.getString(R.string.backup_call_logs_export_success), told { backup.exportCallLogs(app, address) })
        assertEquals(app.getString(R.string.backup_call_logs_import_success), told { backup.importCallLogs(app, address) })
        assertEquals("already there", 2, calls.getCalls().size)
        calls.clearCallLogs()
        told { backup.importCallLogs(app, address) }
        assertEquals(before, calls.getCalls().map { it.copy(id = 0, ids = emptyList()) })
    }

    /** A file made by a later version, or by one before a field existed, still comes back. */
    @Test
    fun aHistoryFileOfAnotherVersionIsRead() {
        file.writeText("""[{"id":1,"number":"0612345678","name":null,"type":1,"date":100,"duration":5,"photoUri":null,"contactId":null,"futureField":{"a":1}}]""")
        told { backup.importCallLogs(app, address) }
        assertEquals(listOf("0612345678"), calls.getCalls().map { it.number })
    }

    @Test
    fun aFailureIsSaidWithItsReason() {
        val nowhere = Uri.parse("file:///nowhere/backup")
        val export = told { backup.exportContacts(app, nowhere) }
        assertTrue(export, export != told { log("1", 1); backup.exportCallLogs(app, address) })
        assertEquals(export, told { backup.exportCallLogs(app, nowhere) })
        val restore = told { backup.importContacts(app, nowhere) }
        assertEquals(restore, told { backup.importCallLogs(app, nowhere) })
        file.writeText("not a history")
        assertTrue(told { backup.importCallLogs(app, address) }.startsWith(restore.substringBefore('/').substringBefore(":")))
    }

    @Test
    fun callsThePhoneRefusesAreCounted() {
        log("0612345678", 100)
        log("0700000000", 200)
        told { backup.exportCallLogs(app, address) }
        calls.clearCallLogs()
        auk.calls.refusesInserts = true
        val said = told { backup.importCallLogs(app, address) }
        assertTrue(said, "2 " in said)
    }
}

package auk.dialer.vroot.modal.db

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.testing.app
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class AukDatabaseTest {
    private val schemas = File("schemas/${AukDatabase::class.java.name}")
    private val latest = schemas.list()!!.maxOf { it.removeSuffix(".json").toInt() }

    /** A database as version [version] of the app left it, from the schema kept in the repository. */
    private fun createOld(name: String, version: Int, fill: (SupportSQLiteDatabase) -> Unit = {}) {
        val schema = Json.parseToJsonElement(File(schemas, "$version.json").readText()).jsonObject.getValue("database").jsonObject
        val callback = object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
                    val table = entity.getValue("tableName").jsonPrimitive.content
                    db.execSQL(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
                schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
                fill(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(app).name(name).callback(callback).build()
        FrameworkSQLiteOpenHelperFactory().create(configuration).use { it.writableDatabase }
    }

    private fun open(name: String, use: (AukDatabase) -> Unit) {
        val database = Room.databaseBuilder(app, AukDatabase::class.java, name)
            .allowMainThreadQueries().addMigrations(*AukDatabase.MIGRATIONS).build()
        try {
            use(database)
        } finally {
            database.close()
        }
    }

    private fun SupportSQLiteDatabase.addContact(name: String) = insert(
        "private_contacts", SQLiteDatabase.CONFLICT_ABORT,
        android.content.ContentValues().apply {
            put("name", name)
            put("nickname", "Lili")
            put("phoneNumbersJson", """["0612345678"]""")
            put("emailsJson", """["alice@example.org"]""")
            put("addressesJson", "[]")
            put("eventsJson", "[]")
            put("isFavorite", 1)
            put("notes", "note")
        }
    )

    /** Private contacts exist only there: every version ever published must open without losing one. */
    @Test
    fun everyOldVersionOpensWithItsPrivateContacts() {
        val oldest = schemas.list()!!.minOf { it.removeSuffix(".json").toInt() }
        for (version in oldest..latest) {
            createOld("v$version", version) { it.addContact("Alice") }
            open("v$version") { database ->
                val contact = database.privateContactDao().getAll().single().toContact()
                assertEquals("v$version", "Alice", contact.name)
                assertEquals("v$version", "Lili", contact.nickname)
                assertEquals("v$version", listOf("0612345678"), contact.phoneNumbers)
                assertEquals("v$version", listOf("alice@example.org"), contact.emails)
                assertEquals("v$version", "note", contact.notes)
                assertTrue("v$version", contact.isFavorite)
                assertEquals("v$version", false, contact.isHidden)
                assertNull("v$version", contact.company)
                assertTrue("v$version", database.numberTagDao().getAll().isEmpty())
                assertTrue("v$version", database.hiddenCallDao().getAll().isEmpty())
            }
        }
    }

    @Test
    fun theVersionOfTheDatabaseHasItsSchemaKept() {
        open("new") { assertEquals(latest, it.openHelper.readableDatabase.version) }
    }

    @Test
    fun tagsAndHiddenCallsOfAnOldVersionAreKept() {
        createOld("tags", 4) { it.execSQL("INSERT INTO number_tags VALUES ('0612345678', 'Livreur', 123)") }
        open("tags") { assertEquals(listOf(NumberTagEntity("0612345678", "Livreur", 123, null)), it.numberTagDao().getAll()) }

        createOld("hidden", 6) { it.execSQL("INSERT INTO hidden_calls VALUES (5, '0612345678', 3, 100, 20, 'c', 'a')") }
        open("hidden") { assertEquals(listOf(HiddenCallEntity(5, "0612345678", 3, 100, 20, "c", "a")), it.hiddenCallDao().getAll()) }
    }

    @Test
    fun aPrivateContactComesBackWhole() {
        val contact = Contact(
            id = "", name = "Alice Durand", nickname = "Lili", company = "Acme",
            phoneNumbers = listOf("0612345678"), phones = listOf(PhoneNumberEntry("0612345678", 0, "Chalet")),
            emails = listOf("a@example.org"), emailEntries = listOf(EmailEntry("a@example.org", 2, null)),
            addresses = listOf("1 rue"), addressEntries = listOf(AddressEntry("1 rue", 3, null)),
            events = listOf(ContactEvent(3, null, "1990-03-12")), photoUri = "file:///photo", isFavorite = true,
            customRingtone = "content://tone", isPrivate = true, isHidden = true, notes = "note"
        )
        open("contacts") {
            val id = it.privateContactDao().insert(PrivateContactEntity.fromContact(contact))
            assertEquals(contact.copy(id = "p$id"), it.privateContactDao().getById(id)!!.toContact())
        }
    }

    @Test
    fun aContactGivenOnlyBareValuesGetsPlainEntries() {
        val bare = Contact(id = "p12", name = "Alice", phoneNumbers = listOf("1"), emails = listOf("a@example.org"), addresses = listOf("1 rue"))
        val entity = PrivateContactEntity.fromContact(bare)
        assertEquals(12, entity.localId)
        val read = entity.toContact()
        assertEquals(listOf(PhoneNumberEntry("1")), read.phones)
        assertEquals(listOf(EmailEntry("a@example.org")), read.emailEntries)
        assertEquals(listOf(AddressEntry("1 rue")), read.addressEntries)
        assertEquals("another kind of id makes a new one", 0, PrivateContactEntity.fromContact(bare.copy(id = "12")).localId)
        assertEquals(0, PrivateContactEntity.fromContact(bare.copy(id = "pX")).localId)
    }

    @Test
    fun aDamagedFieldEmptiesItselfWithoutLosingTheContact() {
        val damaged = PrivateContactEntity(name = "Alice", phoneNumbersJson = "{", emailsJson = "", addressesJson = """["1 rue"]""", eventsJson = "?")
        val contact = damaged.toContact()
        assertEquals("Alice", contact.name)
        assertTrue(contact.phoneNumbers.isEmpty() && contact.emails.isEmpty() && contact.events.isEmpty())
        assertEquals(listOf("1 rue"), contact.addresses)
    }

    @Test
    fun newNumbersReplaceTheOldOnesAlone() {
        val entity = PrivateContactEntity.fromContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("1"), emails = listOf("a@example.org")))
        val changed = entity.withPhones(listOf(PhoneNumberEntry("2", 1))).toContact()
        assertEquals(listOf(PhoneNumberEntry("2", 1)), changed.phones)
        assertEquals(listOf("a@example.org"), changed.emails)
    }

    @Test
    fun contactsAreListedByNameAndHiddenTogether() {
        open("dao") {
            val dao = it.privateContactDao()
            val ids = listOf("Bob", "Alice", "Zoé").map { name -> dao.insert(PrivateContactEntity.fromContact(Contact(id = "", name = name))) }
            assertEquals(listOf("Alice", "Bob", "Zoé"), dao.getAll().map { c -> c.name })
            dao.setHidden(ids.take(2), true)
            assertEquals(mapOf("Alice" to true, "Bob" to true, "Zoé" to false), dao.getAll().associate { c -> c.name to c.isHidden })
            dao.deleteById(ids[0])
            assertNull(dao.getById(ids[0]))
            assertEquals(2, dao.getAll().size)
        }
    }

    @Test
    fun hiddenCallsAreListedNewestFirstAndErasedOneByOneOrAll() {
        open("calls") {
            val dao = it.hiddenCallDao()
            dao.insert(listOf(1L, 3L, 2L).map { date -> HiddenCallEntity(number = "1", type = 1, date = date, duration = 0) })
            assertEquals(listOf(3L, 2L, 1L), dao.getAll().map { c -> c.date })
            dao.delete(dao.getAll().filter { c -> c.date == 2L }.map { c -> c.id })
            assertEquals(listOf(3L, 1L), dao.getAll().map { c -> c.date })
            dao.clear()
            assertTrue(dao.getAll().isEmpty())
        }
    }
}

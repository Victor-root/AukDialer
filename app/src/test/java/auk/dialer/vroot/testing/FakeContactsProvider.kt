package auk.dialer.vroot.testing

import android.accounts.Account
import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentUris
import android.content.ContentValues
import android.content.OperationApplicationException
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.telephony.PhoneNumberUtils
import androidx.core.os.bundleOf
import org.robolectric.Robolectric
import java.io.File

/**
 * Stands in for the phone's address book, on a database of its own with the tables and links of the
 * real one: a contact is made of one or more raw contacts, one per account, themselves made of data
 * rows. It keeps to the rules the app depends on: a name is worked out from its parts or cut into
 * them, a batch is all or nothing and of 500 operations at most, a deleted raw contact stays marked.
 */
class FakeContactsProvider : ContentProvider() {
    private lateinit var db: SQLiteDatabase

    /** As when the user has not given access to the contacts. */
    var refused = false

    /** As when they stop answering. */
    var broken = false

    /** As on a phone whose new contacts all go to a cloud account: none is taken in device storage. */
    var refusesDeviceStorage = false

    /** The account new contacts go to when the system imposes one, from Android 16 on. */
    var cloudDefaultAccount: Account? = null

    /** The size of every batch received. */
    val batches = mutableListOf<Int>()

    override fun onCreate(): Boolean {
        db = SQLiteDatabase.create(null)
        db.execSQL("CREATE TABLE contacts (_id INTEGER PRIMARY KEY AUTOINCREMENT, lookup TEXT, name_raw_contact_id INTEGER, starred INTEGER DEFAULT 0, custom_ringtone TEXT, send_to_voicemail INTEGER DEFAULT 0)")
        db.execSQL("CREATE TABLE raw_contacts (_id INTEGER PRIMARY KEY AUTOINCREMENT, contact_id INTEGER, account_name TEXT, account_type TEXT, deleted INTEGER DEFAULT 0, starred INTEGER DEFAULT 0, custom_ringtone TEXT)")
        db.execSQL("CREATE TABLE data (_id INTEGER PRIMARY KEY AUTOINCREMENT, raw_contact_id INTEGER, mimetype TEXT, ${(1..15).joinToString { "data$it" }}, is_primary INTEGER DEFAULT 0, is_super_primary INTEGER DEFAULT 0)")
        db.execSQL(
            """CREATE VIEW view_contacts AS SELECT c._id, c.lookup, c.name_raw_contact_id, c.starred, c.custom_ringtone, c.send_to_voicemail,
               (SELECT data1 FROM data WHERE raw_contact_id = c.name_raw_contact_id AND mimetype = '${StructuredName.CONTENT_ITEM_TYPE}') AS display_name,
               (SELECT '${ContactsContract.Contacts.CONTENT_URI}/' || c._id || '/photo#' || d._id FROM data d JOIN raw_contacts r ON r._id = d.raw_contact_id
                WHERE r.contact_id = c._id AND r.deleted = 0 AND d.mimetype = '${Photo.CONTENT_ITEM_TYPE}' ORDER BY d.is_super_primary DESC, d._id LIMIT 1) AS photo_uri
               FROM contacts c"""
        )
        db.execSQL(
            """CREATE VIEW view_data AS SELECT d.*, r.contact_id, r.account_name, r.account_type,
               c.display_name, c.photo_uri, c.starred, c.custom_ringtone, c.name_raw_contact_id, c.lookup
               FROM data d JOIN raw_contacts r ON r._id = d.raw_contact_id JOIN view_contacts c ON c._id = r.contact_id WHERE r.deleted = 0"""
        )
        return true
    }

    override fun shutdown() = db.close()

    private fun checkAccess() {
        if (refused) throw SecurityException("contacts: no access")
        check(!broken) { "contacts: no answer" }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        checkAccess()
        fun read(table: String, extra: String? = null): Cursor {
            val where = listOfNotNull(extra, selection).joinToString(" AND ") { "($it)" }.ifEmpty { null }
            return db.query(table, projection, where, selectionArgs, null, null, sortOrder)
        }
        return when (matcher.match(uri)) {
            CONTACTS -> read("view_contacts")
            CONTACT -> read("view_contacts", "_id = ${ContentUris.parseId(uri)}")
            LOOKUP -> read("view_contacts", "lookup = '${uri.lastPathSegment}'")
            RAW_CONTACTS -> read("raw_contacts")
            RAW_CONTACT -> read("raw_contacts", "_id = ${ContentUris.parseId(uri)}")
            DATA -> read("view_data")
            DATA_ROW -> read("view_data", "_id = ${ContentUris.parseId(uri)}")
            PHONES -> read("view_data", "mimetype = '${ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE}'")
            PHONE_LOOKUP -> lookUp(uri.lastPathSegment.orEmpty(), projection!!)
            else -> throw IllegalArgumentException("Unknown address $uri")
        }
    }

    private fun lookUp(number: String, projection: Array<out String>): Cursor {
        val found = MatrixCursor(projection)
        val phones = "mimetype = '${ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE}'"
        db.query("view_data", arrayOf("contact_id", "data1", "display_name", "photo_uri", "starred", "custom_ringtone"), phones, null, null, null, "contact_id").use { c ->
            while (c.moveToNext()) {
                @Suppress("DEPRECATION")
                if (!PhoneNumberUtils.compare(c.getString(1), number)) continue
                found.addRow(projection.map { c.getString(c.getColumnIndexOrThrow(if (it == "_id") "contact_id" else it)) })
            }
        }
        return found
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        checkAccess()
        values!!
        val id = when (matcher.match(uri)) {
            RAW_CONTACTS -> {
                require(!refusesDeviceStorage || values.getAsString("account_type") != null) { "Cannot add contacts to local or SIM accounts" }
                val contactId = db.insertOrThrow("contacts", null, ContentValues().apply {
                    put("starred", values.getAsInteger("starred") ?: 0)
                    put("custom_ringtone", values.getAsString("custom_ringtone"))
                })
                val rawId = db.insertOrThrow("raw_contacts", null, ContentValues(values).apply { put("contact_id", contactId) })
                db.execSQL("UPDATE contacts SET name_raw_contact_id = $rawId, lookup = 'key-$contactId' WHERE _id = $contactId")
                rawId
            }
            DATA -> db.insertOrThrow("data", null, completed(values))
            else -> throw IllegalArgumentException("Cannot insert in $uri")
        }
        changed()
        return ContentUris.withAppendedId(uri, id)
    }

    /** A name given whole is cut into its parts, one given in parts is joined, as Android does. */
    private fun completed(values: ContentValues): ContentValues {
        if (values.getAsString("mimetype") != StructuredName.CONTENT_ITEM_TYPE) return values
        val whole = values.getAsString("data1")
        val parts = listOfNotNull(values.getAsString("data2"), values.getAsString("data3"))
        return ContentValues(values).apply {
            if (whole == null && parts.isNotEmpty()) put("data1", parts.joinToString(" "))
            if (whole != null && parts.isEmpty()) {
                val words = whole.split(" ")
                put("data2", if (words.size > 1) words.dropLast(1).joinToString(" ") else whole)
                put("data3", words.last().takeIf { words.size > 1 })
            }
        }
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        checkAccess()
        values!!
        val count = when (matcher.match(uri)) {
            CONTACT -> db.update("contacts", values, "_id = ${ContentUris.parseId(uri)}", null)
            RAW_CONTACTS -> db.update("raw_contacts", values, selection, selectionArgs)
            DATA -> dataIds(selection, selectionArgs).onEach { (id, mimeType) ->
                val named = ContentValues(values).apply { put("mimetype", mimeType) }
                db.update("data", completed(named), "_id = $id", null)
            }.size
            else -> throw IllegalArgumentException("Cannot update $uri")
        }
        if (count > 0) changed()
        return count
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        checkAccess()
        val count = when (matcher.match(uri)) {
            CONTACT -> {
                val id = ContentUris.parseId(uri)
                db.execSQL("DELETE FROM data WHERE raw_contact_id IN (SELECT _id FROM raw_contacts WHERE contact_id = $id)")
                db.execSQL("UPDATE raw_contacts SET deleted = 1 WHERE contact_id = $id")
                db.delete("contacts", "_id = $id", null)
            }
            DATA -> dataIds(selection, selectionArgs).onEach { (id, _) -> db.delete("data", "_id = $id", null) }.size
            else -> throw IllegalArgumentException("Cannot delete $uri")
        }
        if (count > 0) changed()
        return count
    }

    private fun dataIds(selection: String?, selectionArgs: Array<out String>?): List<Pair<Long, String>> =
        db.query("view_data", arrayOf("_id", "mimetype"), selection, selectionArgs, null, null, null).use { c ->
            generateSequence { if (c.moveToNext()) c.getLong(0) to c.getString(1) else null }.toList()
        }

    override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
        batches += operations.size
        if (operations.size > MAX_BATCH) throw OperationApplicationException("Too many content provider operations between yield points")
        db.beginTransaction()
        return try {
            super.applyBatch(operations).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        checkAccess()
        val photo = db.rawQuery("SELECT data15 FROM view_data WHERE contact_id = ${uri.pathSegments[1]} AND mimetype = '${Photo.CONTENT_ITEM_TYPE}'", null)
            .use { if (it.moveToFirst()) it.getBlob(0) else throw java.io.FileNotFoundException("$uri") }
        val file = File.createTempFile("photo", null, context!!.cacheDir).apply { writeBytes(photo) }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        checkAccess()
        check(method == "queryDefaultAccountForNewContacts") { "Unknown call $method" }
        return bundleOf(
            "key_default_account_state" to if (cloudDefaultAccount == null) 1 else 3,
            "account_name" to cloudDefaultAccount?.name,
            "account_type" to cloudDefaultAccount?.type
        )
    }

    override fun getType(uri: Uri): String? = null

    private fun changed() = context!!.contentResolver.notifyChange(ContactsContract.Contacts.CONTENT_URI, null)

    /** Makes one contact of two, as Android does with the same person in two accounts. */
    fun join(contactId: String, otherId: String) {
        db.execSQL("UPDATE raw_contacts SET contact_id = $contactId WHERE contact_id = $otherId")
        db.execSQL("DELETE FROM contacts WHERE _id = $otherId")
    }

    /** What a query of the tables themselves gives, each row as its values. */
    fun rows(sql: String): List<List<String?>> = db.rawQuery(sql, null).use { c ->
        generateSequence { if (c.moveToNext()) List(c.columnCount) { i -> if (c.getType(i) == Cursor.FIELD_TYPE_BLOB) "blob" else c.getString(i) } else null }.toList()
    }

    companion object {
        private const val MAX_BATCH = 500
        private const val CONTACTS = 1
        private const val CONTACT = 2
        private const val LOOKUP = 3
        private const val RAW_CONTACTS = 4
        private const val RAW_CONTACT = 5
        private const val DATA = 6
        private const val DATA_ROW = 9
        private const val PHONES = 7
        private const val PHONE_LOOKUP = 8

        private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(ContactsContract.AUTHORITY, "contacts", CONTACTS)
            addURI(ContactsContract.AUTHORITY, "contacts/#", CONTACT)
            addURI(ContactsContract.AUTHORITY, "contacts/lookup/*", LOOKUP)
            addURI(ContactsContract.AUTHORITY, "raw_contacts", RAW_CONTACTS)
            addURI(ContactsContract.AUTHORITY, "raw_contacts/#", RAW_CONTACT)
            addURI(ContactsContract.AUTHORITY, "data", DATA)
            addURI(ContactsContract.AUTHORITY, "data/#", DATA_ROW)
            addURI(ContactsContract.AUTHORITY, "data/phones", PHONES)
            addURI(ContactsContract.AUTHORITY, "phone_lookup/*", PHONE_LOOKUP)
        }

        fun install(): FakeContactsProvider =
            Robolectric.buildContentProvider(FakeContactsProvider::class.java).create(ContactsContract.AUTHORITY).get()
    }
}

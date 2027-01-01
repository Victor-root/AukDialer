package auk.dialer.vroot.testing

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.CallLog
import android.provider.CallLog.Calls
import android.provider.VoicemailContract
import androidx.core.content.contentValuesOf
import org.robolectric.Robolectric
import java.io.File

/**
 * Stands in for one of the phone's plain tables (call log, voicemail): each first path segment of its
 * addresses is a table, a second one the id of a row. A column unknown to the table is refused, as
 * the phone does.
 */
abstract class FakeTableProvider(private val columns: Map<String, List<String>>) : ContentProvider() {
    private lateinit var db: SQLiteDatabase

    /** As when the user has not given access. */
    var refused = false

    /** As when the phone's database takes no more rows. */
    var refusesInserts = false

    override fun onCreate(): Boolean {
        db = SQLiteDatabase.create(null)
        columns.forEach { (table, names) -> db.execSQL("CREATE TABLE $table (_id INTEGER PRIMARY KEY AUTOINCREMENT, ${names.joinToString()})") }
        return true
    }

    override fun shutdown() = db.close()

    private fun checkAccess() {
        if (refused) throw SecurityException("no access")
    }

    private fun table(uri: Uri) = uri.pathSegments.first()

    protected open fun idIn(uri: Uri): Long? = uri.pathSegments.getOrNull(1)?.toLong()

    private fun where(uri: Uri, selection: String?): String? {
        val id = idIn(uri)?.let { "_id = $it" }
        // An app keeping to its own rows says so in the address.
        val source = uri.getQueryParameter("source_package")?.let { "source_package = '$it'" }
        return listOfNotNull(id, source, selection).joinToString(" AND ") { "($it)" }.ifEmpty { null }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        checkAccess()
        return db.query(table(uri), projection, where(uri, selection), selectionArgs, null, null, sortOrder)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        checkAccess()
        if (refusesInserts) return null
        val id = db.insertOrThrow(table(uri), null, values)
        changed(uri)
        return ContentUris.withAppendedId(uri.buildUpon().query(null).build(), id)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        checkAccess()
        return db.update(table(uri), values, where(uri, selection), selectionArgs).also { if (it > 0) changed(uri) }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        checkAccess()
        return db.delete(table(uri), where(uri, selection), selectionArgs).also { if (it > 0) changed(uri) }
    }

    /** Where the bytes of a row are kept, for a message's audio. */
    fun file(id: Long) = File(context!!.cacheDir, "${javaClass.simpleName}-$id")

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        checkAccess()
        return ParcelFileDescriptor.open(file(ContentUris.parseId(uri)), ParcelFileDescriptor.parseMode(mode))
    }

    override fun getType(uri: Uri): String? = null

    private fun changed(uri: Uri) = context!!.contentResolver.notifyChange(uri, null)

    fun change(sql: String) = db.execSQL(sql)

    fun rows(sql: String): List<List<String?>> = db.rawQuery(sql, null).use { c ->
        generateSequence { if (c.moveToNext()) List(c.columnCount, c::getString) else null }.toList()
    }
}

/** Puts a call in the phone's log, as Android does. */
fun logCall(
    number: String?, date: Long, type: Int = Calls.INCOMING_TYPE, duration: Long = 60, presentation: Int? = Calls.PRESENTATION_ALLOWED,
    fill: ContentValues.() -> Unit = {}
) {
    app.contentResolver.insert(Calls.CONTENT_URI, ContentValues().apply {
        put(Calls.NUMBER, number)
        put(Calls.DATE, date)
        put(Calls.TYPE, type)
        put(Calls.DURATION, duration)
        put(Calls.NUMBER_PRESENTATION, presentation)
        fill()
    })
}

/** Leaves a message in the phone's voicemail, as its carrier's app would, and gives its id. */
fun leaveVoicemail(number: String?, date: Long, seconds: Int = 5, source: String = "org.example.carrier", vararg more: Pair<String, Any?>): Long = ContentUris.parseId(
    app.contentResolver.insert(
        VoicemailContract.Voicemails.CONTENT_URI,
        contentValuesOf("number" to number, "date" to date, "duration" to seconds, "is_read" to 0, "has_content" to 1, "source_package" to source, *more)
    )!!
)

/** The call log of a phone that does not keep the label of the SIM with each call. */
class FakeCallLogProvider : FakeTableProvider(
    mapOf(
        "calls" to listOf(
            "number", "name", "photo_uri", "lookup_uri", "type INTEGER", "date INTEGER", "duration INTEGER", "presentation INTEGER DEFAULT 1",
            "subscription_component_name", "subscription_id", "new INTEGER", "block_reason INTEGER DEFAULT 0", "call_screening_app_name", "is_read INTEGER"
        )
    )
) {
    val projections = mutableListOf<List<String>?>()

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        projections.add(projection?.toList())
        return super.query(uri, projection, selection, selectionArgs, sortOrder)
    }

    companion object {
        fun install(): FakeCallLogProvider =
            Robolectric.buildContentProvider(FakeCallLogProvider::class.java).create(CallLog.AUTHORITY).get()
    }
}

/** A call log that also keeps the label of the SIM, as Samsung's does. */
class FakeLabelledCallLogProvider : FakeTableProvider(
    mapOf(
        "calls" to listOf(
            "number", "name", "photo_uri", "lookup_uri", "type INTEGER", "date INTEGER", "duration INTEGER", "presentation INTEGER DEFAULT 1",
            "subscription_component_name", "subscription_id", "new INTEGER", "phone_account_label"
        )
    )
) {
    companion object {
        fun install(): FakeLabelledCallLogProvider =
            Robolectric.buildContentProvider(FakeLabelledCallLogProvider::class.java).create(CallLog.AUTHORITY).get()
    }
}

class FakeVoicemailProvider : FakeTableProvider(
    mapOf(
        "voicemail" to listOf(
            "number", "date INTEGER", "duration INTEGER", "is_read INTEGER", "has_content INTEGER", "source_package", "source_data", "mime_type",
            "subscription_component_name", "subscription_id", "transcription", "dirty INTEGER DEFAULT 0", "deleted INTEGER DEFAULT 0", "new INTEGER"
        ),
        "status" to listOf(
            "source_package", "settings_uri", "voicemail_access_uri", "configuration_state INTEGER", "data_channel_state INTEGER",
            "notification_channel_state INTEGER", "quota_occupied INTEGER", "quota_total INTEGER", "phone_account_component_name",
            "phone_account_id", "source_type"
        )
    )
) {
    companion object {
        fun install(): FakeVoicemailProvider =
            Robolectric.buildContentProvider(FakeVoicemailProvider::class.java).create(VoicemailContract.AUTHORITY).get()
    }
}

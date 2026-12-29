package auk.dialer.vroot.testing

import android.app.PendingIntent
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import androidx.core.os.BundleCompat
import androidx.core.os.bundleOf
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException

/** The audio files every app sees, in the phone's media library. */
class FakeMediaProvider : FakeTableProvider(
    mapOf("external_primary" to listOf("_display_name", "mime_type", "relative_path", "is_recording INTEGER", "is_pending INTEGER", "_size INTEGER", "date_modified INTEGER"))
) {
    // content://media/external_primary/audio/media/3 is row 3.
    override fun idIn(uri: Uri): Long? = uri.pathSegments.getOrNull(3)?.toLong()

    /** Has the library read the files it was given, as Android does on its own. */
    fun scan() = rows("SELECT _id FROM external_primary").forEach { (id) ->
        change("UPDATE external_primary SET _size = ${file(id!!.toLong()).length()} WHERE _id = $id")
    }

    /** Whether the files belong to another app, or to an earlier install: only the user may have them deleted. */
    var areForeign = false

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        if (areForeign) throw SecurityException("not this app's")
        return super.delete(uri, selection, selectionArgs)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
        "create_delete_request" -> bundleOf("result" to PendingIntent.getActivity(context, 0, Intent(DELETE_REQUEST), PendingIntent.FLAG_IMMUTABLE))
        else -> super.call(method, arg, extras)
    }

    companion object {
        const val DELETE_REQUEST = "org.example.media.DELETE"

        fun install(): FakeMediaProvider = Robolectric.buildContentProvider(FakeMediaProvider::class.java).create(MediaStore.AUTHORITY).get()
    }
}

/** A folder of the phone the user can hand to an app: a real one, in the test's own space. */
class FakeFolderProvider : ContentProvider() {
    private lateinit var root: File

    /** As when the phone's storage has no room left. */
    var full = false

    override fun onCreate(): Boolean {
        root = File(context!!.cacheDir, "picked folder").apply { mkdirs() }
        return true
    }

    val address: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root")
    val files get() = root.listFiles().orEmpty().toList()
    fun file(name: String) = File(root, name)

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(projection!!).apply {
            for (file in files) {
                newRow().add(Document.COLUMN_DOCUMENT_ID, file.name).add(Document.COLUMN_DISPLAY_NAME, file.name).add(Document.COLUMN_SIZE, file.length())
                    .add(Document.COLUMN_LAST_MODIFIED, file.lastModified()).add(Document.COLUMN_MIME_TYPE, if (file.extension == "m4a") "audio/mp4" else "text/plain")
            }
        }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val uri = BundleCompat.getParcelable(extras!!, "uri", Uri::class.java)!!
        return when (method) {
            "android:createDocument" -> {
                val name = extras.getString(Document.COLUMN_DISPLAY_NAME)!!
                file(name).createNewFile()
                bundleOf("uri" to DocumentsContract.buildDocumentUriUsingTree(uri, name))
            }
            "android:deleteDocument" -> {
                if (!file(DocumentsContract.getDocumentId(uri)).delete()) throw FileNotFoundException("no such file")
                Bundle.EMPTY
            }
            else -> error("Unknown call $method")
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (full) throw FileNotFoundException("no room left")
        return ParcelFileDescriptor.open(file(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.parseMode(mode))
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun getType(uri: Uri): String? = null

    companion object {
        private const val AUTHORITY = "org.example.folders"

        fun install(): FakeFolderProvider =
            Robolectric.buildContentProvider(FakeFolderProvider::class.java).create(AUTHORITY).get()
    }
}

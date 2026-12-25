package auk.dialer.vroot.controller

import android.app.RecoverableSecurityException
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.noted
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import auk.dialer.vroot.controller.util.PreferenceManager
import java.io.File

/** Where finished call recordings are kept, stored in the preferences as its [value]. */
enum class RecordingLocation(val value: Int) {
    /** [RecordingStorage.sharedFolder]: kept when the app is uninstalled, seen by the phone's file manager. */
    Recordings(0),

    /** The app's own folder: no other app reads it, and uninstalling the app deletes it. */
    Private(1),

    /** A folder the user picked. */
    Custom(2);

    companion object {
        fun of(value: Int): RecordingLocation = entries.firstOrNull { it.value == value } ?: Recordings
    }
}

/** A saved recording, wherever it is kept. */
data class StoredRecording(
    val uri: Uri,
    val name: String,
    val size: Long,
    val modified: Long,
    val location: RecordingLocation
)

/**
 * The recordings where they are kept. A call is always recorded into the app's own folder, which
 * both ways of capturing it can write to; a finished recording then moves to the chosen place, and
 * one that could not move yet (a custom folder no longer reachable) stays listed where it is until
 * it can. That same move takes the recordings made before the choice existed along.
 */
object RecordingStorage {

    private const val MIME_TYPE = "audio/mp4"

    /** The folder every app sees, as the settings name it. Android has one for recordings from 12 on. */
    val sharedFolder: String =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Environment.DIRECTORY_RECORDINGS else Environment.DIRECTORY_MUSIC) + "/AukDialer"
    private val sharedRelativePath = "$sharedFolder/"
    private val sharedCollection: Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** The folder a call is recorded into, inside the app's own storage. */
    fun workingDirectory(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        return File(base, "CallRecordings").apply { if (!exists()) mkdirs() }
    }

    fun location(prefs: PreferenceManager): RecordingLocation =
        RecordingLocation.of(prefs.getInt(PreferenceManager.KEY_RECORDING_LOCATION, RecordingLocation.Recordings.value))

    /** The folder picked for [RecordingLocation.Custom], while the app may still write to it. */
    fun customFolder(context: Context, prefs: PreferenceManager): Uri? {
        val folder = prefs.getString(PreferenceManager.KEY_RECORDING_FOLDER, null)?.let(Uri::parse) ?: return null
        val granted = context.contentResolver.persistedUriPermissions.any {
            it.uri == folder && it.isReadPermission && it.isWritePermission
        }
        return folder.takeIf { granted }
    }

    /** Keeps the folder the user just picked, and lets go of the one picked before. */
    fun setCustomFolder(context: Context, prefs: PreferenceManager, folder: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val previous = prefs.getString(PreferenceManager.KEY_RECORDING_FOLDER, null)?.let(Uri::parse)
        context.contentResolver.takePersistableUriPermission(folder, flags)
        if (previous != null && previous != folder) {
            runCatching { context.contentResolver.releasePersistableUriPermission(previous, flags) }.noted { "recordings" }
        }
        prefs.setString(PreferenceManager.KEY_RECORDING_FOLDER, folder.toString())
    }

    /**
     * Whether the recordings a previous install left in [sharedFolder] can be listed: Android
     * only shows an app the files it made itself, unless it may read audio files.
     */
    fun canReadSharedRecordings(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, sharedReadPermission) == PackageManager.PERMISSION_GRANTED

    val sharedReadPermission: String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) android.Manifest.permission.READ_MEDIA_AUDIO
        else android.Manifest.permission.READ_EXTERNAL_STORAGE

    /**
     * Blocking. Moves the finished recordings still in the app's own folder to the chosen place,
     * then lists the recordings of every place, so that none is lost from sight by changing it.
     */
    fun list(context: Context, prefs: PreferenceManager, recording: File?): List<StoredRecording> {
        val location = location(prefs)
        val folder = customFolder(context, prefs)
        if (location == RecordingLocation.Custom && folder == null) {
            Journal.note { "recordings: the chosen folder is no longer allowed, they stay in the app's own" }
        }
        if (location != RecordingLocation.Private) {
            workingFiles(context, recording).forEach { file ->
                val moved = when (location) {
                    RecordingLocation.Recordings -> copyToShared(context, file)
                    RecordingLocation.Custom -> folder != null && copyToFolder(context, folder, file)
                    RecordingLocation.Private -> false
                }
                if (moved) file.delete()
            }
        }
        return workingFiles(context, recording).map { file ->
            StoredRecording(Uri.fromFile(file), file.name, file.length(), file.lastModified(), RecordingLocation.Private)
        } + listShared(context) + (folder?.let { listFolder(context, it) } ?: emptyList())
    }

    fun delete(context: Context, recording: StoredRecording): Boolean = runCatching {
        when (recording.location) {
            RecordingLocation.Private -> File(requireNotNull(recording.uri.path)).delete()
            RecordingLocation.Recordings -> context.contentResolver.delete(recording.uri, null, null) > 0
            RecordingLocation.Custom -> DocumentsContract.deleteDocument(context.contentResolver, recording.uri)
        }
    }.noted { "recordings" }.getOrDefault(false)

    /**
     * What asks the user to delete [recordings] the app may not delete on its own: in the shared
     * folder, those an earlier install made. Null when there are none. Android 10 asks for one at a
     * time, and leaves the deleting to the app once allowed: see [deletesOnceAllowed].
     */
    fun deleteRequest(context: Context, recordings: List<StoredRecording>): IntentSender? {
        val shared = recordings.filter { it.location == RecordingLocation.Recordings }.map { it.uri }
        if (shared.isEmpty()) return null
        if (!deletesOnceAllowed) return MediaStore.createDeleteRequest(context.contentResolver, shared).intentSender
        return try {
            context.contentResolver.delete(shared.first(), null, null)
            null
        } catch (e: RecoverableSecurityException) {
            e.userAction.actionIntent.intentSender
        }
    }

    val deletesOnceAllowed: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    /** A link another app can open: the app's own files go through its file provider. */
    fun shareUri(context: Context, recording: StoredRecording): Uri =
        if (recording.location == RecordingLocation.Private) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(requireNotNull(recording.uri.path)))
        } else {
            recording.uri
        }

    /** The finished recordings in the app's own folder, the one being recorded left out. */
    private fun workingFiles(context: Context, recording: File?): List<File> =
        workingDirectory(context).listFiles()
            ?.filter { it.isFile && it.length() > 0 && it != recording }
            .orEmpty()

    private fun copyToShared(context: Context, file: File): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Audio.Media.MIME_TYPE, MIME_TYPE)
            put(MediaStore.Audio.Media.RELATIVE_PATH, sharedRelativePath)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) put(MediaStore.Audio.Media.IS_RECORDING, 1)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(sharedCollection, values) }.noted { "recordings" }.getOrNull() ?: return false
        return runCatching {
            requireNotNull(resolver.openOutputStream(uri)).use { output -> file.inputStream().use { it.copyTo(output) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        }.noted { "recordings" }.onFailure { runCatching { resolver.delete(uri, null, null) }.noted { "recordings" } }.isSuccess
    }

    private fun copyToFolder(context: Context, folder: Uri, file: File): Boolean {
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        val created = runCatching { DocumentsContract.createDocument(resolver, parent, MIME_TYPE, file.name) }.noted { "recordings" }.getOrNull()
            ?: return false
        return runCatching {
            requireNotNull(resolver.openOutputStream(created)).use { output -> file.inputStream().use { it.copyTo(output) } }
        }.noted { "recordings" }.onFailure { runCatching { DocumentsContract.deleteDocument(resolver, created) }.noted { "recordings" } }.isSuccess
    }

    private fun listShared(context: Context): List<StoredRecording> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED
        )
        return runCatching {
            context.contentResolver.query(
                sharedCollection, projection, "${MediaStore.Audio.Media.RELATIVE_PATH} = ?", arrayOf(sharedRelativePath), null
            )?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val size = cursor.getLong(2)
                        if (size <= 0) continue
                        add(
                            StoredRecording(
                                uri = ContentUris.withAppendedId(sharedCollection, cursor.getLong(0)),
                                name = cursor.getString(1),
                                size = size,
                                modified = cursor.getLong(3) * 1000,
                                location = RecordingLocation.Recordings
                            )
                        )
                    }
                }
            }
        }.noted { "recordings" }.getOrNull().orEmpty()
    }

    private fun listFolder(context: Context, folder: Uri): List<StoredRecording> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        return runCatching {
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val size = cursor.getLong(2)
                        val mime = cursor.getString(4).orEmpty()
                        // The folder may hold other files: only recordings are listed.
                        if (size <= 0 || !mime.startsWith("audio/")) continue
                        add(
                            StoredRecording(
                                uri = DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(0)),
                                name = cursor.getString(1),
                                size = size,
                                modified = cursor.getLong(3),
                                location = RecordingLocation.Custom
                            )
                        )
                    }
                }
            }
        }.noted { "recordings" }.getOrNull().orEmpty()
    }
}

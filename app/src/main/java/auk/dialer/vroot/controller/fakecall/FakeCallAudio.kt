package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.journal.Journal
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import auk.dialer.vroot.controller.util.PreferenceManager
import java.io.File
import java.io.IOException

/**
 * What the fake caller says: a copy of the audio file the user picked, so that it still plays once
 * that file is moved or deleted. Left out of the phone's backups, whose size is limited.
 */
class FakeCallAudio(private val context: Context, private val prefs: PreferenceManager) {
    private val copy get() = File(context.noBackupFilesDir, "fake_call_audio")

    /** The audio to play, or null when the caller stays silent. */
    val file: File? get() = copy.takeIf { it.exists() }

    /** The name the picked file had. */
    val name: String? get() = file?.let { prefs.getString(PreferenceManager.KEY_FAKE_CALL_AUDIO_NAME, null) ?: it.name }

    /** Copies [uri], false when it cannot be read: the audio already there is then kept. */
    fun set(uri: Uri): Boolean {
        val incoming = File(context.noBackupFilesDir, "fake_call_audio.new")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                incoming.outputStream().use { input.copyTo(it) }
            } ?: return false
            if (!incoming.renameTo(copy)) return false
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
            prefs.setString(PreferenceManager.KEY_FAKE_CALL_AUDIO_NAME, name)
            true
        } catch (e: IOException) {
            Journal.failed(e) { "fake call" }
            false
        } catch (e: SecurityException) {
            Journal.failed(e) { "fake call" }
            false
        } finally {
            incoming.delete()
        }
    }

    fun remove() {
        copy.delete()
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_AUDIO_NAME, null)
    }
}

package auk.dialer.vroot.controller.vvm

import auk.dialer.vroot.controller.journal.noted
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.VoicemailContract

/**
 * Asks the app a voicemail came from to download its audio. Visual voicemail kept by the phone's own
 * system often lists a message before its audio is down, then only fetches it when the dialer asks.
 */
object VoicemailFetchRequest {

    // The intent the system's own voicemail apps listen to: the message's address, with the app it
    // belongs to as a parameter, as the stock dialer sends it.
    private fun intent(context: Context, id: Long, sourcePackage: String): Intent {
        val uri = ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, id)
            .buildUpon()
            .appendQueryParameter(VoicemailContract.PARAM_KEY_SOURCE_PACKAGE, sourcePackage)
            .build()
        val type = runCatching { context.contentResolver.getType(uri) }.noted { "voicemail" }.getOrNull()
        return Intent(VoicemailContract.ACTION_FETCH_VOICEMAIL)
            .setDataAndType(uri, type)
            .setPackage(sourcePackage)
    }

    /** Whether [sourcePackage] takes download requests at all. */
    fun isOffered(context: Context, sourcePackage: String): Boolean =
        runCatching {
            context.packageManager.queryBroadcastReceivers(intent(context, 0, sourcePackage), 0).isNotEmpty()
        }.noted { "voicemail" }.getOrDefault(false)

    /** Sends the request; false when [sourcePackage] does not take any. */
    fun send(context: Context, id: Long, sourcePackage: String): Boolean {
        if (!isOffered(context, sourcePackage)) return false
        return runCatching { context.sendBroadcast(intent(context, id, sourcePackage)) }.noted { "voicemail" }.isSuccess
    }
}

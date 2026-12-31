package auk.dialer.vroot

import android.content.Intent
import com.ramcosta.composedestinations.spec.Direction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The page of a contact, or its form, opened by another app. */
class ContactActivity : LoneScreenActivity() {
    override suspend fun ready(): Direction? {
        val showsCalls = intent.action == Intent.ACTION_VIEW
        if (showsCalls) calls.fetchLogs()
        val request = withContext(Dispatchers.IO) { contactRequest(intent) } ?: return null
        request.contactId?.let { contacts.prefetchFullContact(it, CONTACT_WAIT_MS) }
        if (showsCalls) withTimeoutOrNull(EXTRAS_WAIT_MS) { calls.isLoading.first { !it } }
        return request.screen
    }

    private companion object {
        const val CONTACT_WAIT_MS = 1_000L
    }
}

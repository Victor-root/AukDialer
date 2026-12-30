package auk.dialer.vroot.modal.repository

import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.content.Context
import android.content.ComponentName
import android.content.ContentValues
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.callerPresentation
import auk.dialer.vroot.controller.util.hiddenCallerLabel
import auk.dialer.vroot.modal.`interface`.ICallLogRepository
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.controller.util.phoneLookupKey
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.db.HiddenCallDao
import auk.dialer.vroot.modal.db.HiddenCallEntity

class CallLogRepository(
    private val contentResolver: ContentResolver,
    private val context: Context,
    private val contactsRepo: IContactsRepository,
    private val hiddenCallDao: HiddenCallDao
) : ICallLogRepository {

    private val preferenceManager = auk.dialer.vroot.controller.util.PreferenceManager(context)

    private val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

    companion object {
        /** [PreferenceManager.KEY_HIDDEN_CONTACT_CALLS] when those calls are kept out of the call log. */
        const val HIDDEN_CALLS_KEPT_OUT = 1
        private const val SIM_LABEL = "phone_account_label"
    }

    // This extra column belongs to some manufacturers. Ask for the provider's column
    // names once without loading any calls or sending an invalid projection on every refresh.
    private val callColumns by lazy {
        val columns = mutableListOf(
            CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
            CallLog.Calls.CACHED_PHOTO_URI, CallLog.Calls.CACHED_LOOKUP_URI,
            CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION,
            CallLog.Calls.PHONE_ACCOUNT_ID, CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
            CallLog.Calls.NUMBER_PRESENTATION
        )
        val hasLabel = try {
            contentResolver.query(CallLog.Calls.CONTENT_URI, null, "0", null, null)
                ?.use { it.getColumnIndex(SIM_LABEL) >= 0 } == true
        } catch (e: IllegalArgumentException) {
            // Some providers require an explicit projection or restrict the selection.
            false
        } catch (e: android.database.SQLException) {
            false
        }
        if (hasLabel) columns.add(SIM_LABEL)
        columns.toTypedArray()
    }

    override fun getCalls(): List<CallLogEntry> {
        val callLogs = mutableListOf<CallLogEntry>()

        val allContacts = runCatching { contactsRepo.getContacts() }.noted { "call history: reading the contacts" }.getOrDefault(emptyList())
        val contactMap = mutableMapOf<String, Contact>()
        allContacts.forEach { contact ->
            contact.phoneNumbers.forEach { number ->
                contactMap[phoneLookupKey(number)] = contact
            }
        }
        val keptOut = if (preferenceManager.getInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, 0) == HIDDEN_CALLS_KEPT_OUT) {
            allContacts.filter { it.isHidden }.flatMap { it.phoneNumbers }.mapTo(HashSet(), ::phoneLookupKey)
        } else {
            emptySet()
        }
        synchronized(hiddenCallsLock) { fileHiddenCalls(keptOut) }

        try {
            contentResolver.query(CallLog.Calls.CONTENT_URI, callColumns, null, null, "${CallLog.Calls.DATE} DESC")
                ?.use { parseCursor(it, callLogs, contactMap) }
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
        }

        val simCache = mutableMapOf<String, String>()
        hiddenCallDao.getAll().forEach { call ->
            callLogs.add(
                CallLogEntry(
                    id = -call.id,
                    number = call.number,
                    name = call.number,
                    type = call.type,
                    date = call.date,
                    duration = call.duration,
                    photoUri = null,
                    contactId = null,
                    simLabel = simLabel(call.accountComponent, call.accountId, simCache),
                    isBlocked = call.type == CallLog.Calls.BLOCKED_TYPE,
                    types = listOf(call.type),
                    ids = listOf(-call.id),
                    isHiddenContact = true
                )
            )
        }
        callLogs.sortByDescending { it.date }
        return callLogs
    }

    private val hiddenCallsLock = Any()

    /**
     * Moves the calls with the numbers in [keptOut] from the system call log into the app's own
     * store, and those of any other number back. Copied before they are deleted, so a failure
     * midway leaves a call in both places rather than in neither.
     */
    private fun fileHiddenCalls(keptOut: Set<String>) {
        val stored = hiddenCallDao.getAll()
        val toRestore = stored.filter { phoneLookupKey(it.number) !in keptOut }
        if (toRestore.isNotEmpty()) {
            val restored = toRestore.filter { call ->
                val values = ContentValues().apply {
                    put(CallLog.Calls.NUMBER, call.number)
                    put(CallLog.Calls.TYPE, call.type)
                    put(CallLog.Calls.DATE, call.date)
                    put(CallLog.Calls.DURATION, call.duration)
                    put(CallLog.Calls.NEW, 0)
                    call.accountComponent?.let { put(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME, it) }
                    call.accountId?.let { put(CallLog.Calls.PHONE_ACCOUNT_ID, it) }
                }
                runCatching { contentResolver.insert(CallLog.Calls.CONTENT_URI, values) }.noted { "call history" }.getOrNull() != null
            }
            hiddenCallDao.delete(restored.map { it.id })
            Journal.note { "call history: ${restored.size} of ${toRestore.size} hidden calls put back in the phone's" }
        }
        if (keptOut.isEmpty()) return

        val moving = mutableListOf<Pair<Long, HiddenCallEntity>>()
        try {
            contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE,
                    CallLog.Calls.DURATION, CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME, CallLog.Calls.PHONE_ACCOUNT_ID
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val number = cursor.getString(1) ?: continue
                    if (number.isEmpty() || phoneLookupKey(number) !in keptOut) continue
                    moving += cursor.getLong(0) to HiddenCallEntity(
                        number = number,
                        type = cursor.getInt(2),
                        date = cursor.getLong(3),
                        duration = cursor.getLong(4),
                        accountComponent = cursor.getString(5),
                        accountId = cursor.getString(6)
                    )
                }
            }
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
            return
        }
        if (moving.isEmpty()) return
        hiddenCallDao.insert(moving.map { it.second })
        Journal.note { "call history: ${moving.size} calls of hidden contacts taken out of the phone's" }
        deleteSystemCalls(moving.map { it.first })
    }

    private fun simLabel(componentStr: String?, accountId: String?, cache: MutableMap<String, String>): String? {
        if (accountId.isNullOrEmpty() || componentStr.isNullOrEmpty()) return null
        return cache.getOrPut("$componentStr/$accountId") {
            try {
                val componentName = ComponentName.unflattenFromString(componentStr)
                if (componentName != null) {
                    telecomManager?.getPhoneAccount(PhoneAccountHandle(componentName, accountId))?.label?.toString() ?: ""
                } else ""
            } catch (e: Exception) { "" }
        }.takeIf { it.isNotEmpty() }
    }

    override fun saveCallLog(entry: CallLogEntry): Boolean {
        return try {
            // Restoring the same backup twice would otherwise double every call.
            if (isLogged(entry)) return true

            val values = ContentValues().apply {
                put(CallLog.Calls.NUMBER, entry.number)
                put(CallLog.Calls.NUMBER_PRESENTATION, entry.presentation)
                put(CallLog.Calls.TYPE, entry.type)
                put(CallLog.Calls.DATE, entry.date)
                put(CallLog.Calls.DURATION, entry.duration)
                // Restored history, not calls waiting to be noticed.
                put(CallLog.Calls.NEW, 0)
            }
            contentResolver.insert(CallLog.Calls.CONTENT_URI, values) != null
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
            false
        }
    }

    /** Whether the phone, or the app for a hidden contact, has this call already. A withheld one has no number to compare. */
    private fun isLogged(entry: CallLogEntry): Boolean {
        val keptOut = hiddenCallDao.getAll().any { it.number == entry.number && it.date == entry.date && it.type == entry.type }
        if (keptOut) return true
        return contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER),
            "${CallLog.Calls.DATE} = ? AND ${CallLog.Calls.TYPE} = ?",
            arrayOf(entry.date.toString(), entry.type.toString()),
            null
        )?.use { cursor ->
            generateSequence { cursor.takeIf { it.moveToNext() } }.any { entry.number.isEmpty() || it.getString(0) == entry.number }
        } ?: false
    }

    private fun contactIdFromLookupUri(lookupUri: String): String? {
        return try {
            val segments = Uri.parse(lookupUri).pathSegments
            segments.lastOrNull { it.toLongOrNull() != null } ?: segments.lastOrNull()
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
            null
        }
    }

    private fun parseCursor(cursor: Cursor, callLogs: MutableList<CallLogEntry>, contactMap: Map<String, Contact>) {
        val idIdx = cursor.getColumnIndex(CallLog.Calls._ID)
        val numberIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
        val cachedNameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
        val cachedPhotoIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_PHOTO_URI)
        val cachedLookupIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_LOOKUP_URI)
        val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
        val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
        val durationIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
        val presentationIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER_PRESENTATION)

        val labelIdx = cursor.getColumnIndex(SIM_LABEL)
        val accountIdIdx = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
        val componentNameIdx = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME)

        val simCache = mutableMapOf<String, String>()
        val unknownLabel = context.getString(R.string.label_unknown)

        while (cursor.moveToNext()) {
            val callId = cursor.getLong(idIdx)
            val presentation = callerPresentation(
                cursor.getString(numberIdx),
                if (presentationIdx != -1) cursor.getInt(presentationIdx) else CallLog.Calls.PRESENTATION_ALLOWED
            )
            // A withheld or unknown caller has no number to show, call back, save or block: keep it
            // empty and name the row after the reason instead of leaving it blank.
            val hiddenLabel = hiddenCallerLabel(context, cursor.getString(numberIdx), presentation)
            val number = if (hiddenLabel != null) "" else cursor.getString(numberIdx) ?: unknownLabel
            val type = cursor.getInt(typeIdx)
            val date = cursor.getLong(dateIdx)
            val duration = cursor.getLong(durationIdx)
            
            var simLabel = if (labelIdx != -1) cursor.getString(labelIdx) else null
            
            // REJECTED_TYPE is a call the user declined, not one the block list stopped.
            val isBlocked = type == CallLog.Calls.BLOCKED_TYPE
            
            if (simLabel.isNullOrEmpty() && accountIdIdx != -1 && componentNameIdx != -1) {
                simLabel = simLabel(cursor.getString(componentNameIdx), cursor.getString(accountIdIdx), simCache)
            }

            if (simLabel?.isEmpty() == true) simLabel = null

            val matchedContact = if (number.isEmpty()) null else contactMap[phoneLookupKey(number)]
            // A hidden contact's call shows its number alone, whatever name the system kept for it.
            val isHiddenContact = matchedContact?.isHidden == true

            // The system often stores an empty name for a number it could not name: no name, then.
            val displayName = when {
                hiddenLabel != null -> hiddenLabel
                isHiddenContact -> null
                else -> matchedContact?.name ?: cursor.getString(cachedNameIdx)?.takeIf { it.isNotBlank() }
            }
            val photoUri = if (hiddenLabel != null || isHiddenContact) null else matchedContact?.photoUri ?: cursor.getString(cachedPhotoIdx)
            val contactId = if (hiddenLabel != null || isHiddenContact) null else matchedContact?.id ?: cursor.getString(cachedLookupIdx)?.let {
                contactIdFromLookupUri(it)
            }

            callLogs.add(
                CallLogEntry(
                    id = callId,
                    number = number,
                    name = displayName ?: number,
                    type = type,
                    date = date,
                    duration = duration,
                    photoUri = photoUri,
                    contactId = contactId,
                    simLabel = simLabel,
                    isBlocked = isBlocked,
                    types = listOf(type),
                    ids = listOf(callId),
                    isHiddenContact = isHiddenContact,
                    presentation = presentation
                )
            )
        }
    }

    override fun deleteCallLog(number: String) {
        val key = phoneLookupKey(number)
        hiddenCallDao.delete(hiddenCallDao.getAll().filter { phoneLookupKey(it.number) == key }.map { it.id })
        try {
            contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls.NUMBER} = ?",
                arrayOf(number)
            )
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
        }
    }

    // The calls kept in the app's own store carry their id there negated.
    override fun deleteCallLogsByIds(ids: List<Long>) {
        val (stored, system) = ids.partition { it < 0 }
        if (stored.isNotEmpty()) hiddenCallDao.delete(stored.map { -it })
        deleteSystemCalls(system)
    }

    private fun deleteSystemCalls(ids: List<Long>) {
        if (ids.isEmpty()) return
        try {
            val selection = "${CallLog.Calls._ID} IN (${ids.joinToString(",")})"
            val deleted = contentResolver.delete(CallLog.Calls.CONTENT_URI, selection, null)
            Journal.note { "call history: the phone deleted $deleted of ${ids.size} calls" }
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
        }
    }

    override fun clearCallLogs() {
        hiddenCallDao.clear()
        try {
            contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
        }
    }
}

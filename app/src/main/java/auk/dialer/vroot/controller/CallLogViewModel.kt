package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.util.PerfLog
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.modal.`interface`.ICallLogRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.data.CallLogIndex
import auk.dialer.vroot.modal.data.CallLogFilter
import auk.dialer.vroot.modal.data.CallLogSort
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.repository.CallLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog

class CallLogViewModel(
    private val callLogRepo: ICallLogRepository,
    private val contentResolver: ContentResolver,
    private val preferenceManager: PreferenceManager
) : ViewModel() {

    /**
     * One entry per call, for anything showing or deleting single calls. Without the calls with
     * hidden contacts when those are kept out of the call log: [callIndex], which a contact's page
     * reads, still has them.
     */
    private val _allCalls = MutableStateFlow<List<CallLogEntry>>(emptyList())
    val allCalls: StateFlow<List<CallLogEntry>> = _allCalls.asStateFlow()

    /** The same calls, looked up by contact and number. */
    private val _callIndex = MutableStateFlow(CallLogIndex())
    val callIndex: StateFlow<CallLogIndex> = _callIndex.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _selectedFilter = MutableStateFlow(CallLogFilter.All)
    val selectedFilter = _selectedFilter.asStateFlow()

    private val _sortOrder = MutableStateFlow(CallLogSort.fromOrdinal(preferenceManager.getInt(PreferenceManager.KEY_CALL_LOG_SORT_ORDER, 0)))
    val sortOrder = _sortOrder.asStateFlow()

    // The system writes the log several times as a call ends: those changes are taken as one.
    private val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            Journal.note { "call history: the phone says it changed" }
            reload(CHANGE_DEBOUNCE_MS)
        }
    }

    private var fetchJob: Job? = null

    init {
        try {
            contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, contentObserver)
        } catch (e: SecurityException) {
            Journal.failed(e) { "call history" }
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            contentResolver.unregisterContentObserver(contentObserver)
        } catch (e: Exception) {
            Journal.failed(e) { "call history" }
        }
    }

    fun setFilter(newFilter: CallLogFilter) {
        _selectedFilter.value = newFilter
    }

    fun setSortOrder(order: CallLogSort) {
        preferenceManager.setInt(PreferenceManager.KEY_CALL_LOG_SORT_ORDER, order.ordinal)
        _sortOrder.value = order
    }

    fun fetchLogs() = reload(0)

    private var hiddenNumbers: Set<String>? = null

    /**
     * The numbers of the hidden contacts, as they load and change: their calls then show, or are
     * filed, differently, so the log is read again.
     */
    fun setHiddenNumbers(numbers: Set<String>) {
        val before = hiddenNumbers
        hiddenNumbers = numbers
        if (before != null && before != numbers) fetchLogs()
    }

    /** One load at a time, the latest: an older one finishing last would bring back deleted calls. */
    private fun reload(debounceMs: Long) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(debounceMs)
            if (_allCalls.value.isEmpty()) {
                _isLoading.value = true
            }
            val calls = PerfLog.timed({ "call history: ${it.size} calls read" }) { callLogRepo.getCalls() }
            val index = CallLogIndex(calls)
            ensureActive()
            val keptOut = preferenceManager.getInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, 0) ==
                CallLogRepository.HIDDEN_CALLS_KEPT_OUT
            _callIndex.value = index
            _allCalls.value = if (keptOut) calls.filterNot { it.isHiddenContact } else calls
            _isLoading.value = false
        }
    }

    private companion object {
        const val CHANGE_DEBOUNCE_MS = 250L
    }

    fun deleteCallLog(number: String) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "call history: deletes the calls of one number" }
            callLogRepo.deleteCallLog(number)
            fetchLogs()
        }
    }

    fun deleteCallLogsByIds(ids: List<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "call history: deletes ${ids.size} calls" }
            callLogRepo.deleteCallLogsByIds(ids)
            fetchLogs()
        }
    }

    fun clearCallLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "call history: clears it" }
            callLogRepo.clearCallLogs()
            fetchLogs()
        }
    }
}

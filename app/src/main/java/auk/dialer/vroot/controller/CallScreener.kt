package auk.dialer.vroot.controller

import android.telecom.Call
import android.telecom.CallScreeningService
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.modal.data.IncomingRule
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Asked by Telecom before a call rings: keeps silent the calls of the contacts set not to ring, which
 * [CallService] then turns away. Every other call goes on as usual.
 */
class CallScreener : CallScreeningService() {
    private val contactsRepository: IContactsRepository by inject()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onScreenCall(details: Call.Details) {
        scope.launch {
            val number = details.handle?.schemeSpecificPart.orEmpty()
            val rule = runCatching { contactsRepository.getIncomingRuleOf(number) }.noted { "call screening" }.getOrNull()
            val silent = rule != null && rule != IncomingRule.Ring
            if (silent) Journal.note { "call screening: kept silent, as set for this contact" }
            respondToCall(details, CallResponse.Builder().setSilenceCall(silent).build())
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}

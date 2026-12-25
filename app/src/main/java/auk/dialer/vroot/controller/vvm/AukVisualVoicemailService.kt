package auk.dialer.vroot.controller.vvm

import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import android.telecom.PhoneAccountHandle
import android.telephony.TelephonyManager
import android.telephony.VisualVoicemailService
import android.telephony.VisualVoicemailSms

/**
 * Bound by the telephony framework when this app is the default dialer and a
 * carrier OMTP SMS matching the registered filter arrives.
 *
 * STATUS replies carry the mailbox credentials, which are persisted encrypted;
 * SYNC messages are wake-up signals that hand off to [VvmSyncWorker].
 */
class AukVisualVoicemailService : VisualVoicemailService() {

    override fun onCellServiceConnected(task: VisualVoicemailTask, phoneAccountHandle: PhoneAccountHandle) {
        try {
            Journal.note { "voicemail: a SIM is on its network" }
        } finally {
            safeFinish(task)
        }
    }

    override fun onSmsReceived(task: VisualVoicemailTask, sms: VisualVoicemailSms) {
        try {
            val prefix = sms.prefix ?: "<no-prefix>"
            val fields = sms.fields

            OmtpStatusParser.parseStatus(prefix, fields)?.let {
                handleParsedStatus(sms.phoneAccountHandle, it)
                return
            }
            OmtpSyncParser.parseSync(prefix, fields)?.let {
                handleParsedSync(it)
                return
            }

            // Vendor-specific or malformed frame: record its shape only. Field
            // values are never logged, they can hold the mailbox password.
            Journal.note { "voicemail: a carrier message of a kind unknown, with ${fields?.size() ?: 0} fields" }
        } finally {
            safeFinish(task)
        }
    }

    private fun handleParsedSync(sync: OmtpSyncMessage) {
        Journal.note { "voicemail: the carrier says ${sync.eventType.name}, ${if (sync.shouldTriggerSync()) "to read again" else "nothing to do"}" }
        if (!sync.shouldTriggerSync()) return
        // Hand off to WorkManager rather than a bare thread: this process can be
        // killed right after the task finishes, and the request survives that.
        VvmSyncWorker.enqueueAutoSync(applicationContext, trigger = "sms:${sync.eventType.name}")
    }

    private fun handleParsedStatus(
        phoneAccountHandle: PhoneAccountHandle?,
        status: OmtpStatusMessage,
    ) {
        val subscriptionId = phoneAccountHandle?.let(::subscriptionIdFor)

        if (subscriptionId != null) {
            try {
                VvmCredentialsStore(this).store(subscriptionId, status)
            } catch (e: Exception) {
                Journal.failed(e) { "voicemail" }
            }
        } else {
            Journal.note { "voicemail: the SIM this answer is for is NOT found, its access is lost" }
        }

        if (phoneAccountHandle != null) {
            VvmStatusWriter(this)
                .writeStatus(phoneAccountHandle.id, phoneAccountHandle.componentName?.flattenToString(), status)
                .noted { "voicemail: writing its state" }
        }

        Journal.note {
            "voicemail: the carrier answers ${status.provisioningState.name}, " +
                "access ${if (status.hasUsableImapCredentials()) "given" else "not given"}, code ${status.returnCode ?: "none"}"
        }

        // A carrier that recognises the line but has not switched the mailbox on
        // answers NEW_USER and ships no credentials. Only an activation request
        // moves it forward; without one the feature would sit there forever
        // looking provisioned-but-empty.
        if (subscriptionId != null && status.provisioningState == ProvisioningState.NEW_USER) {
            requestActivation(subscriptionId)
        }
    }

    /**
     * The SIM a phone account belongs to, as Android itself resolves it.
     *
     * [PhoneAccountHandle.getId] cannot tell: it holds the subscription id on some versions, and on
     * others the SIM's serial number with a trailing padding that SubscriptionInfo leaves out.
     */
    private fun subscriptionIdFor(phoneAccountHandle: PhoneAccountHandle): Int? = try {
        getSystemService(TelephonyManager::class.java)
            ?.createForPhoneAccountHandle(phoneAccountHandle)
            // The subscription id, under the only name Android 10 gives it.
            ?.networkSpecifier
            ?.toIntOrNull()
    } catch (e: Exception) {
        Journal.failed(e) { "voicemail" }
        null
    }

    private fun requestActivation(subscriptionId: Int) {
        val now = System.currentTimeMillis()
        if (now - lastActivationAttemptMs < ACTIVATION_COOLDOWN_MS) return
        lastActivationAttemptMs = now
        val config = VvmCarrierConfig.read(this, subscriptionId)
        when (val result = VvmRequestSender.sendActivate(this, config)) {
            is VvmRequestSender.Result.Sent ->
                Journal.note { "voicemail: activation asked of the carrier" }
            is VvmRequestSender.Result.Skipped ->
                Journal.note { "voicemail: activation not asked, ${result.reason}" }
            is VvmRequestSender.Result.Failed ->
                Journal.note { "voicemail: activation FAILED, ${result.errorType}" }
        }
    }

    override fun onSimRemoved(task: VisualVoicemailTask, phoneAccountHandle: PhoneAccountHandle) {
        try {
            Journal.note { "voicemail: a SIM was taken out" }
        } finally {
            safeFinish(task)
        }
    }

    override fun onStopped(task: VisualVoicemailTask) {
        try {
            Journal.note { "voicemail: the phone stops the service" }
        } finally {
            safeFinish(task)
        }
    }

    private fun safeFinish(task: VisualVoicemailTask) {
        try {
            task.finish()
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
        }
    }

    companion object {

        /** Keeps a carrier that keeps answering NEW_USER from being spammed. */
        private const val ACTIVATION_COOLDOWN_MS = 5 * 60 * 1000L

        @Volatile
        private var lastActivationAttemptMs = 0L
    }
}

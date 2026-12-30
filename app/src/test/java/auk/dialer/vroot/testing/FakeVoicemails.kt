package auk.dialer.vroot.testing

import auk.dialer.vroot.modal.data.Voicemail
import auk.dialer.vroot.modal.data.VoicemailProbeResult
import auk.dialer.vroot.modal.data.VoicemailStatus
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

/** A mailbox whose answers the test decides. */
class FakeVoicemails : IVoicemailRepository {
    @Volatile var state = VoicemailStatus.Ready
    @Volatile var messages = listOf<Voicemail>()
    @Volatile var sync: Result<Int> = Result.success(0)
    @Volatile var sent = true
    @Volatile var offersContent = true
    val undeletable = mutableSetOf<Long>()
    @Volatile var gate: CountDownLatch? = null
    val asked = CopyOnWriteArrayList<String>()

    override fun isDefaultDialer() = true
    override fun getStatus() = state
    override fun getVoicemails() = messages
    override fun markAsRead(id: Long, isRead: Boolean): Result<Unit> {
        asked += "read $id $isRead"
        messages = messages.map { if (it.id == id) it.copy(isRead = isRead) else it }
        return Result.success(Unit)
    }
    override fun delete(id: Long): Result<Unit> {
        gate?.holdBack()
        asked += "delete $id"
        if (id in undeletable) return Result.failure(IllegalStateException("no"))
        messages = messages.filterNot { it.id == id }
        return Result.success(Unit)
    }
    override fun requestContent(voicemail: Voicemail): Boolean { asked += "content ${voicemail.id}"; return offersContent }
    override fun registerSmsFilter(provisionMissing: Boolean): Result<Int> { asked += "filter $provisionMissing"; return Result.success(1) }
    override fun requestProvisioning(): List<VoicemailProbeResult> { asked += "status"; return listOf(VoicemailProbeResult(1, "Un", sent, "")) }
    override fun requestActivation(): List<VoicemailProbeResult> { asked += "activate"; return listOf(VoicemailProbeResult(1, "Un", true, "")) }
    override fun syncNow(): Result<Int> { gate?.holdBack(); asked += "sync"; return sync }
}

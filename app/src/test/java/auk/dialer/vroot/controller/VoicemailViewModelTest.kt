package auk.dialer.vroot.controller

import android.content.ContentUris
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.provider.VoicemailContract
import android.provider.VoicemailContract.Voicemails
import android.telephony.CarrierConfigManager
import androidx.lifecycle.ViewModelStore
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.Voicemail
import auk.dialer.vroot.modal.data.VoicemailProbeResult
import auk.dialer.vroot.modal.data.VoicemailStatus
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import auk.dialer.vroot.testing.FakeVoicemailProvider
import auk.dialer.vroot.testing.app
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
class VoicemailViewModelTest {
    /** A mailbox whose answers the test decides. */
    private class FakeVoicemails : IVoicemailRepository {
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
            gate?.await()
            asked += "delete $id"
            if (id in undeletable) return Result.failure(IllegalStateException("no"))
            messages = messages.filterNot { it.id == id }
            return Result.success(Unit)
        }
        override fun requestContent(voicemail: Voicemail): Boolean { asked += "content ${voicemail.id}"; return offersContent }
        override fun registerSmsFilter(provisionMissing: Boolean): Result<Int> { asked += "filter $provisionMissing"; return Result.success(1) }
        override fun requestProvisioning(): List<VoicemailProbeResult> { asked += "status"; return listOf(VoicemailProbeResult(1, "Un", sent, "")) }
        override fun requestActivation(): List<VoicemailProbeResult> { asked += "activate"; return listOf(VoicemailProbeResult(1, "Un", true, "")) }
        override fun syncNow(): Result<Int> { gate?.await(); asked += "sync"; return sync }
    }

    private val mailbox = FakeVoicemails()
    private lateinit var provider: FakeVoicemailProvider
    private lateinit var model: VoicemailViewModel
    private val owner = ViewModelStore()

    @Before
    fun setUp() {
        provider = FakeVoicemailProvider.install()
        model = VoicemailViewModel(mailbox, app.contentResolver, app)
        owner.put("voicemail", model)
    }

    @After
    fun tearDown() = owner.clear()

    private fun pass(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun waitUntil(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!done()) {
            check(System.nanoTime() < deadline) { "still waiting for: $what" }
            pass()
            Thread.sleep(2)
        }
    }

    private fun voicemail(id: Long, read: Boolean = false, content: Boolean = true) =
        Voicemail(id, "111", id, 5, read, content, "org.example.carrier", null)

    private fun show(vararg messages: Voicemail) {
        mailbox.messages = messages.toList()
        model.fetchVoicemails()
        waitUntil("the list") { model.voicemails.value == mailbox.messages }
    }

    private fun carrierAnswers(status: VoicemailStatus) {
        mailbox.state = status
        app.contentResolver.notifyChange(VoicemailContract.Status.CONTENT_URI, null)
    }

    private fun text(id: Int) = app.getString(id)

    // The list

    @Test
    fun theListAndTheStatusComeTogether() {
        assertTrue(model.isLoading.value)
        mailbox.state = VoicemailStatus.NotProvisioned
        show(voicemail(1), voicemail(2))
        assertFalse(model.isLoading.value)
        assertEquals(VoicemailStatus.NotProvisioned, model.status.value)
    }

    @Test
    fun theListFollowsThePhone() {
        show(voicemail(1))
        mailbox.messages = listOf(voicemail(2), voicemail(1))
        app.contentResolver.notifyChange(Voicemails.CONTENT_URI, null)
        waitUntil("the new one") { model.voicemails.value.size == 2 }
    }

    @Test
    fun aCarrierKnownLateIsListenedTo() {
        app.sendBroadcast(Intent(CarrierConfigManager.ACTION_CARRIER_CONFIG_CHANGED))
        waitUntil("the filter") { "filter true" in mailbox.asked }
        waitUntil("the list is read") { !model.isLoading.value }
    }

    @Test
    fun aDeletedMessageLeavesAtOnceAndNeverFlashesBack() {
        show(voicemail(1), voicemail(2))
        mailbox.gate = CountDownLatch(1)
        model.delete(setOf(1))
        assertEquals(listOf(2L), model.voicemails.value.map { it.id })
        model.fetchVoicemails()
        Thread.sleep(100)
        pass()
        assertEquals("the phone still has it", listOf(2L), model.voicemails.value.map { it.id })
        mailbox.gate!!.countDown()
        waitUntil("it is deleted") { mailbox.messages.size == 1 }
        pass()
        assertNull(model.message.value)
    }

    @Test
    fun aMessageThatCannotBeDeletedComesBackAndItIsSaid() {
        show(voicemail(1), voicemail(2))
        mailbox.undeletable += 1
        mailbox.gate = CountDownLatch(1)
        model.delete(setOf(1, 2))
        assertTrue(model.voicemails.value.isEmpty())
        mailbox.gate!!.countDown()
        waitUntil("it comes back") { model.voicemails.value.map { it.id } == listOf(1L) }
        assertEquals(text(R.string.voicemail_delete_failed), model.message.value)
        model.consumeMessage()
        assertNull(model.message.value)
    }

    // Reading the mailbox

    @Test
    fun aReadingSaysHowItWent() {
        var found: Int? = -1
        mailbox.gate = CountDownLatch(1)
        model.syncNow { found = it }
        waitUntil("it reads") { model.isSyncing.value }
        model.syncNow { error("one at a time") }
        mailbox.gate!!.countDown()
        waitUntil("nothing new") { model.syncFoundNothing.value }
        assertEquals(0, found)
        assertFalse(model.isSyncing.value || model.syncFailed.value)
        model.consumeSyncFoundNothing()
        assertFalse(model.syncFoundNothing.value)

        mailbox.sync = Result.success(2)
        model.syncNow { found = it }
        waitUntil("two new") { found == 2 && !model.isSyncing.value }
        pass(100)
        assertFalse("the list says it by itself", model.syncFoundNothing.value)

        mailbox.sync = Result.failure(IllegalStateException("no network"))
        mailbox.state = VoicemailStatus.ServerUnreachable
        model.syncNow { found = it }
        waitUntil("the failure") { model.syncFailed.value }
        assertNull(found)
        assertEquals("the reason is known by then", VoicemailStatus.ServerUnreachable, model.status.value)
        model.consumeSyncFailed()
        assertFalse(model.syncFailed.value)
    }

    // Setting it up with the carrier

    private fun askTheCarrier(thenIs: CarrierSetup = CarrierSetup.Waiting) {
        model.setUpWithCarrier()
        waitUntil("the request") { "status" in mailbox.asked && model.carrierSetup.value == thenIs }
    }

    /** How long goes by, in the phone's own time, before [done]. */
    private fun timeUntil(what: String, done: () -> Boolean): Long {
        val start = SystemClock.uptimeMillis()
        waitUntil(what) { pass(500); done() }
        return SystemClock.uptimeMillis() - start
    }

    @Test
    fun aCarrierThatAnswersIsCheckedThroughToItsMailbox() {
        askTheCarrier()
        assertEquals("listening comes before asking", listOf("filter false", "status"), mailbox.asked)
        mailbox.gate = CountDownLatch(1)
        carrierAnswers(VoicemailStatus.Ready)
        waitUntil("the mailbox is checked") { model.carrierSetup.value == CarrierSetup.Checking }
        model.setUpWithCarrier()
        mailbox.gate!!.countDown()
        waitUntil("it works") { model.carrierSetup.value == CarrierSetup.Working }
        assertEquals("asked once", 1, mailbox.asked.count { it == "status" })
    }

    @Test
    fun aMailboxThatDoesNotOpenIsNoSuccess() {
        askTheCarrier()
        mailbox.sync = Result.failure(IllegalStateException())
        carrierAnswers(VoicemailStatus.AuthenticationRejected)
        waitUntil("it failed") { model.carrierSetup.value == CarrierSetup.Failed(VoicemailStatus.AuthenticationRejected) }
    }

    @Test
    fun aCarrierThatRefusesIsSaidTo() {
        askTheCarrier()
        carrierAnswers(VoicemailStatus.ServiceRefused)
        waitUntil("it is refused") { model.carrierSetup.value == CarrierSetup.Failed(VoicemailStatus.ServiceRefused) }
        assertFalse("sync" in mailbox.asked)
    }

    @Test
    fun aRequestThatCannotGoIsSaidTo() {
        mailbox.sent = false
        askTheCarrier(thenIs = CarrierSetup.Failed(null))
        mailbox.sent = true
        mailbox.asked.clear()
        askTheCarrier()
    }

    @Test
    fun aSilentCarrierIsAskedToOpenTheMailboxThenGivenUp() {
        askTheCarrier()
        val first = timeUntil("the second request") { "activate" in mailbox.asked }
        assertTrue("$first", first in 30_000..45_000)
        assertEquals(CarrierSetup.Waiting, model.carrierSetup.value)
        val second = timeUntil("it is given up") { model.carrierSetup.value == CarrierSetup.NoAnswer }
        assertTrue("$second", second in 58_000..75_000)
        assertEquals(1, mailbox.asked.count { it == "activate" })
    }

    @Test
    fun anAnswerThatChangesNothingKeepsWaiting() {
        askTheCarrier()
        carrierAnswers(VoicemailStatus.NotProvisioned)
        pass(1000)
        Thread.sleep(50)
        assertEquals(CarrierSetup.Waiting, model.carrierSetup.value)
        carrierAnswers(VoicemailStatus.Ready)
        waitUntil("it works") { model.carrierSetup.value == CarrierSetup.Working }
    }

    @Test
    fun aMailboxBeingOpenedIsGivenTime() {
        askTheCarrier()
        carrierAnswers(VoicemailStatus.ActivationPending)
        waitUntil("it is being opened") { model.carrierSetup.value == CarrierSetup.Activating }
        pass(9 * 60_000)
        carrierAnswers(VoicemailStatus.Ready)
        waitUntil("it works") { model.carrierSetup.value == CarrierSetup.Working }
        assertFalse("activate" in mailbox.asked)
    }

    // Listening

    private fun soundOf(id: Long) {
        val uri = ContentUris.withAppendedId(Voicemails.CONTENT_URI, id)
        provider.file(id).writeText("voice")
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(app, uri), ShadowMediaPlayer.MediaInfo(5000, 0))
    }

    @Test
    fun aMessagePlayedIsMarkedRead() {
        soundOf(1)
        show(voicemail(1))
        model.togglePlayback(voicemail(1))
        waitUntil("it plays") { model.playback.value.isPlaying }
        assertEquals(1L to 5000, model.playback.value.run { playingId to durationMs })
        waitUntil("it is read") { model.voicemails.value.single().isRead }
        model.togglePlayback(voicemail(1, read = true))
        assertFalse(model.playback.value.isPlaying)
        assertEquals("only once", 1, mailbox.asked.count { it == "read 1 true" })
    }

    @Test
    fun deletingTheOneThatPlaysStopsIt() {
        soundOf(1)
        show(voicemail(1), voicemail(2))
        model.togglePlayback(voicemail(1))
        waitUntil("it plays") { model.playback.value.isPlaying }
        model.delete(setOf(2))
        assertTrue(model.playback.value.isPlaying)
        model.delete(setOf(1))
        assertEquals(PlaybackState(), model.playback.value)
    }

    @Test
    fun leavingTheTabStopsTheMessage() {
        soundOf(1)
        show(voicemail(1))
        model.togglePlayback(voicemail(1))
        waitUntil("it plays") { model.playback.value.isPlaying }
        model.stopPlayback()
        assertNull(model.playback.value.playingId)
        model.togglePlayback(voicemail(1))
        waitUntil("it plays") { model.playback.value.isPlaying }
        owner.clear()
        assertNull("nor does it outlive its screen", model.playback.value.playingId)
    }

    @Test
    fun theSpeakerIsOnUntilTurnedOff() {
        assertTrue(model.isSpeakerOn.value)
        model.toggleSpeaker()
        assertFalse(model.isSpeakerOn.value)
        model.toggleSpeaker()
        assertTrue(model.isSpeakerOn.value)
    }

    @Test
    fun aMessageWhoseFileIsGoneSaysSo() {
        show(voicemail(1))
        model.togglePlayback(voicemail(1))
        assertTrue(model.audioUnavailable.value)
        model.consumeAudioUnavailable()
        assertFalse(model.audioUnavailable.value)
    }

    // A message whose sound is still at its app's

    @Test
    fun aSoundNotDownYetIsAskedForThenPlayed() {
        soundOf(1)
        show(voicemail(1, content = false))
        model.togglePlayback(voicemail(1, content = false))
        waitUntil("it is asked for") { model.downloadingId.value == 1L }
        model.togglePlayback(voicemail(1, content = false))
        pass(2000)
        assertFalse(model.playback.value.isPlaying)
        show(voicemail(1))
        waitUntil("it plays") { model.playback.value.isPlaying }
        assertNull(model.downloadingId.value)
        assertEquals("asked once", 1, mailbox.asked.count { it == "content 1" })
    }

    @Test
    fun aSoundThatNeverComesOrIsNotOfferedIsSaidTo() {
        show(voicemail(1, content = false))
        model.togglePlayback(voicemail(1, content = false))
        waitUntil("it is asked for") { model.downloadingId.value == 1L }
        pass(46_000)
        assertNull(model.downloadingId.value)
        assertEquals(text(R.string.voicemail_audio_download_failed), model.message.value)
        mailbox.offersContent = false
        model.togglePlayback(voicemail(1, content = false))
        waitUntil("it is not offered") { model.message.value == text(R.string.voicemail_audio_not_offered) }
        assertNull(model.downloadingId.value)
    }
}

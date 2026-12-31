package auk.dialer.vroot.modal.repository

import android.Manifest
import android.app.NotificationManager
import android.content.ContentUris
import android.content.Context
import android.content.IntentFilter
import android.os.PersistableBundle
import android.provider.VoicemailContract.Voicemails
import android.telephony.CarrierConfigManager
import android.telephony.TelephonyManager
import androidx.core.content.contentValuesOf
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import auk.dialer.vroot.controller.vvm.OmtpStatusParser
import auk.dialer.vroot.controller.vvm.VvmCredentialsStore
import auk.dialer.vroot.controller.vvm.VvmSyncWorker
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.VoicemailStatus
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeKeystore
import auk.dialer.vroot.testing.Mailbox
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.lineOf
import auk.dialer.vroot.testing.leaveVoicemail
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.Executors

/** The voicemail kept by the phone and by the carrier, whose mailbox is a real server here. */
@RunWith(RobolectricTestRunner::class)
class VoicemailRepositoryTest {
    @get:Rule
    val auk = AppRule()

    @get:Rule
    val mailbox = Mailbox()

    private lateinit var repository: IVoicemailRepository
    private val store get() = VvmCredentialsStore(app)
    private val rows get() = auk.voicemails.rows("SELECT number, date, duration, is_read, has_content, source_data, mime_type, subscription_id FROM voicemail ORDER BY _id")

    @Before
    fun setUp() {
        FakeKeystore.install()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        ReflectionHelpers.setStaticField(VoicemailRepository::class.java, "lastSyncFailure", null)
        ReflectionHelpers.setStaticField(VoicemailRepository::class.java, "lastAutoProvisionAttemptMs", 0L)
        grant(Manifest.permission.READ_PHONE_STATE, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS)
        setDefaultDialer()
        setSubscriptions(subscription(1, 0, "Un", 0))
        carrierKnown(1)
        repository = auk.get()
    }

    private fun carrierKnown(id: Int, type: String = TelephonyManager.VVM_TYPE_OMTP) {
        lineOf(id)
        shadowOf(app.getSystemService(CarrierConfigManager::class.java)).setConfigForSubId(id, PersistableBundle().apply {
            putString(CarrierConfigManager.KEY_VVM_TYPE_STRING, type)
            putString(CarrierConfigManager.KEY_VVM_DESTINATION_NUMBER_STRING, "21101")
            putInt(CarrierConfigManager.KEY_VVM_PORT_NUMBER_INT, 20481)
        })
    }

    private fun openMailbox(id: Int = 1, state: String = "R", password: String = Mailbox.PASSWORD) =
        store.store(id, OmtpStatusParser.parseStatus("STATUS", mailbox.settings(state, password))!!)

    private fun put(number: String?, date: Long, source: String = "org.example.carrier", vararg more: Pair<String, Any?>): Long =
        leaveVoicemail(number, date, source = source, more = more)

    // Reading the carrier's mailbox

    @Test
    fun newMessagesComeInWithTheirSound() {
        openMailbox()
        mailbox.receive("+33612345678@carrier.example", audio = "voice one", seconds = 12)
        mailbox.receive("0711111111@carrier.example", audio = "voice two", seconds = null, type = "audio/mpeg")
        assertEquals(2, repository.syncNow().getOrThrow())
        assertEquals(
            listOf(
                listOf("+33612345678", "1700000000000", "12", "0", "1", "1", "audio/AMR", "icc1"),
                listOf("0711111111", "1700000000000", null, "0", "1", "2", "audio/mpeg", "icc1")
            ).map { it.map { value -> value?.lowercase() } },
            rows.map { it.map { value -> value?.lowercase() } }
        )
        val first = repository.getVoicemails().first { it.number == "+33612345678" }
        assertEquals("voice one", app.contentResolver.openInputStream(ContentUris.withAppendedId(Voicemails.CONTENT_URI, first.id))!!.reader().readText())
        assertEquals("left unread at the carrier", listOf(false, false), mailbox.read)
    }

    @Test
    fun aMessageAlreadyHereIsNotTakenAgain() {
        openMailbox()
        mailbox.receive("111@carrier.example")
        repository.syncNow()
        mailbox.receive("222@carrier.example")
        assertEquals(1, repository.syncNow().getOrThrow())
        assertEquals(0, repository.syncNow().getOrThrow())
        assertEquals(listOf("111", "222"), rows.map { it[0] })
    }

    @Test
    fun aMessageWhoseSoundWasLostIsTakenAgainInItsOwnPlace() {
        openMailbox()
        mailbox.receive("111@carrier.example")
        repository.syncNow()
        auk.voicemails.change("UPDATE voicemail SET has_content = 0")
        repository.syncNow()
        assertEquals("one line still, with its sound", "1", rows.single()[4])
    }

    @Test
    fun aMessageWithoutACallerOrADateIsKeptAllTheSame() {
        openMailbox()
        mailbox.receive(from = null, sentAt = null)
        repository.syncNow()
        assertEquals("", rows.single()[0])
        assertTrue(rows.single()[1]!!.toLong() > 1_700_000_000_000)
    }

    @Test
    fun aMessageThePhoneDoesNotTakeIsNotCountedAndComesNextTime() {
        openMailbox()
        mailbox.receive("111@carrier.example")
        auk.voicemails.refusesInserts = true
        assertEquals(0, repository.syncNow().getOrThrow())
        assertTrue(rows.isEmpty())
        auk.voicemails.refusesInserts = false
        assertEquals(1, repository.syncNow().getOrThrow())
        assertEquals("111", rows.single()[0])
    }

    @Test
    fun anAccessLackingAPieceIsNotTried() {
        store.store(1, OmtpStatusParser.parseStatus("STATUS", mailbox.settings("R", ""))!!)
        assertTrue(repository.syncNow().isFailure)
        assertTrue(rows.isEmpty())
    }

    @Test
    fun anEmptyMailboxIsNoFailure() {
        openMailbox()
        assertEquals(0, repository.syncNow().getOrThrow())
        assertEquals(VoicemailStatus.Ready, repository.getStatus())
    }

    @Test
    fun withoutAMailboxThereIsNothingToRead() {
        assertEquals(0, repository.syncNow().getOrThrow())
    }

    @Test
    fun aRefusedPasswordAndAnUnreachableServerAreToldApart() {
        openMailbox(password = "wrong")
        assertTrue(repository.syncNow().isFailure)
        assertEquals(VoicemailStatus.AuthenticationRejected, repository.getStatus())
        openMailbox()
        mailbox.close()
        assertTrue(repository.syncNow().isFailure)
        assertEquals(VoicemailStatus.ServerUnreachable, repository.getStatus())
        mailbox.open()
        openMailbox()
        assertTrue(repository.syncNow().isSuccess)
        assertEquals("the trouble is over", VoicemailStatus.Ready, repository.getStatus())
    }

    @Test
    fun oneSimsTroubleDoesNotHideTheOthersMessages() {
        setSubscriptions(subscription(1, 0, "Un", 0), subscription(2, 1, "Deux", 0))
        carrierKnown(2)
        openMailbox(1, password = "wrong")
        openMailbox(2)
        mailbox.receive("111@carrier.example")
        assertEquals(1, repository.syncNow().getOrThrow())
        assertEquals("icc2", rows.single()[7])
        assertEquals(VoicemailStatus.Ready, repository.getStatus())
    }

    // Read and deleted on both sides

    @Test
    fun aMessageReadHereIsReadAtTheCarrierToo() {
        openMailbox()
        mailbox.receive("111@carrier.example")
        mailbox.receive("222@carrier.example")
        repository.syncNow()
        val second = repository.getVoicemails().first { it.number == "222" }
        assertTrue(repository.markAsRead(second.id, true).isSuccess)
        assertEquals(listOf(false, true), mailbox.read)
        assertTrue(repository.getVoicemails().first { it.id == second.id }.isRead)
        repository.markAsRead(second.id, false)
        assertEquals(listOf(false, false), mailbox.read)
        assertTrue("no such message", repository.markAsRead(999, true).isFailure)
    }

    @Test
    fun aMessageDeletedHereIsDeletedAtTheCarrierToo() {
        openMailbox()
        mailbox.receive("111@carrier.example")
        mailbox.receive("222@carrier.example")
        repository.syncNow()
        val first = repository.getVoicemails().first { it.number == "111" }
        assertTrue(repository.delete(first.id).isSuccess)
        assertEquals(1, mailbox.count)
        assertEquals("222", repository.getVoicemails().single().number)
        assertEquals("it does not come back", 0, repository.syncNow().getOrThrow())
        assertTrue(repository.delete(first.id).isFailure)
    }

    @Test
    fun anotherAppsMessageIsOnlyDeletedFromThePhone() {
        openMailbox()
        mailbox.receive("111@carrier.example")
        val theirs = put("111", 1, more = arrayOf("source_data" to "1"))
        assertTrue(repository.delete(theirs).isSuccess)
        assertEquals("their own mailbox is theirs to keep", 1, mailbox.count)
    }

    @Test
    fun withTwoSimsAMessageOfNeitherIsNotGuessed() {
        setSubscriptions(subscription(1, 0, "Un", 0), subscription(2, 1, "Deux", 0))
        openMailbox(1)
        openMailbox(2)
        mailbox.receive("111@carrier.example")
        val unknown = put("111", 1, app.packageName, "source_data" to "1", "subscription_id" to "another")
        assertTrue(repository.delete(unknown).isSuccess)
        assertEquals(1, mailbox.count)
    }

    // The list

    @Test
    fun theListIsTheLatestFirstWithTheContactsNames() {
        auk.get<IContactsRepository>().saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("+33612345678")))
        put("+33612345678@carrier.example", 100, more = arrayOf("is_read" to 1, "has_content" to 0))
        put(null, 300)
        put("222", 200, more = arrayOf("duration" to -4))
        put("333", 400, more = arrayOf("deleted" to 1))
        val list = repository.getVoicemails()
        assertEquals(listOf(null, "222", "+33612345678"), list.map { it.number })
        assertEquals(listOf(null, null, "Alice"), list.map { it.contactName })
        assertEquals("no time below zero", 0, list[1].durationSeconds)
        assertTrue(list[2].isRead && !list[2].hasContent)
        assertFalse(list[1].isRead)
    }

    @Test
    fun theSameMessageKeptByTwoAppsShowsOnce() {
        put("111", 100_000)
        val ours = put("111", 130_000, app.packageName)
        put("111", 400_000)
        put("222", 131_000)
        val list = repository.getVoicemails()
        assertEquals(listOf(400_000L, 131_000L, 130_000L), list.map { it.date })
        assertEquals("the app's own is the one kept", ours, list.last().id)
    }

    @Test
    fun twoMessagesOfOneCallerInARowBothShow() {
        put("111", 100_000, app.packageName)
        put("111", 110_000, app.packageName)
        assertEquals(2, repository.getVoicemails().size)
    }

    @Test
    fun aPhoneThatRefusesTheListShowsNone() {
        put("111", 1)
        auk.voicemails.refused = true
        assertTrue(repository.getVoicemails().isEmpty())
        assertTrue(repository.markAsRead(1, true).isFailure)
        assertTrue(repository.delete(1).isFailure)
    }

    @Test
    fun aMessageWhoseSoundIsNotDownIsAskedOfItsApp() {
        val id = put("111", 1, more = arrayOf("has_content" to 0))
        val message = repository.getVoicemails().single()
        assertFalse("its app takes no request", repository.requestContent(message))
        assertTrue(shadowApp.broadcastIntents.none { it.action == "android.intent.action.FETCH_VOICEMAIL" })
        val receiver = android.content.ComponentName("org.example.carrier", "Fetch")
        shadowOf(app.packageManager).addReceiverIfNotPresent(receiver)
        shadowOf(app.packageManager).addIntentFilterForReceiver(receiver, IntentFilter("android.intent.action.FETCH_VOICEMAIL").apply {
            addDataScheme("content")
        })
        assertTrue(repository.requestContent(message))
        val sent = shadowApp.broadcastIntents.last()
        assertEquals("org.example.carrier", sent.`package`)
        assertEquals(id, ContentUris.parseId(sent.data!!.buildUpon().clearQuery().build()))
        assertEquals("org.example.carrier", sent.data!!.getQueryParameter("source_package"))
        assertFalse(repository.requestContent(message.copy(sourcePackage = null)))
    }

    // Where things stand

    @Test
    fun theStatusSaysWhatIsLackingFirst() {
        openMailbox()
        setDefaultDialer(false)
        assertEquals(VoicemailStatus.NotDefaultDialer, repository.getStatus())
        setDefaultDialer()
        carrierKnown(1, "vvm_type_cvvm")
        assertEquals(VoicemailStatus.CarrierUnsupported, repository.getStatus())
        carrierKnown(1, "")
        assertEquals(VoicemailStatus.CarrierSettingsMissing, repository.getStatus())
        carrierKnown(1)
        assertEquals(VoicemailStatus.Ready, repository.getStatus())
        for ((state, status) in mapOf("N" to VoicemailStatus.ActivationPending, "B" to VoicemailStatus.ServiceRefused, "U" to VoicemailStatus.ServiceRefused, "?" to VoicemailStatus.NotProvisioned)) {
            openMailbox(state = state)
            assertEquals(status, repository.getStatus())
        }
        store.clear(1)
        assertEquals(VoicemailStatus.NotProvisioned, repository.getStatus())
    }

    // Asking the carrier

    @Test
    fun theCarriersMessagesAreHeardAndTheMissingSettingsAskedFor() {
        val line = lineOf(1)
        assertEquals(1, repository.registerSmsFilter().getOrThrow())
        assertEquals("//VVM", line.visualVoicemailSmsFilterSettings.clientPrefix)
        assertEquals("STATUS", line.lastSentVisualVoicemailSmsParams.text)
        assertEquals("a reading every few hours", WorkInfo.State.ENQUEUED, WorkManager.getInstance(app).getWorkInfosForUniqueWork(VvmSyncWorker.WORK_PERIODIC_SYNC).get().single().state)
        val again = lineOf(1)
        repository.registerSmsFilter()
        assertNull("not twice in a minute", again.lastSentVisualVoicemailSmsParams)
    }

    @Test
    fun settingsAlreadyHereAreNotAskedAgain() {
        openMailbox()
        val line = lineOf(1)
        repository.registerSmsFilter()
        assertNull(line.lastSentVisualVoicemailSmsParams)
        store.clear(1)
        repository.registerSmsFilter(provisionMissing = false)
        assertNull(line.lastSentVisualVoicemailSmsParams)
    }

    @Test
    fun aCarrierTheAppCannotTalkToKeepsItsMessages() {
        carrierKnown(1, "vvm_type_cvvm")
        val line = lineOf(1)
        assertTrue(repository.registerSmsFilter().isFailure)
        assertNull(line.visualVoicemailSmsFilterSettings)
        carrierKnown(1)
        setDefaultDialer(false)
        assertTrue(repository.registerSmsFilter().isFailure)
    }

    @Test
    fun eachSimIsAskedAndSaysHowItWent() {
        setSubscriptions(subscription(1, 0, "Un", 0), subscription(2, 1, "Deux", 0))
        carrierKnown(2, "vvm_type_cvvm")
        val first = lineOf(1)
        assertEquals(listOf(1 to true, 2 to false), repository.requestProvisioning().map { it.subscriptionId to it.success })
        assertEquals("STATUS", first.lastSentVisualVoicemailSmsParams.text)
        repository.requestActivation()
        assertTrue(first.lastSentVisualVoicemailSmsParams.text.startsWith("Activate:"))
    }

    // In the background

    private val notifications get() = app.getSystemService(NotificationManager::class.java).activeNotifications.size

    private fun readInTheBackground(attempt: Int = 0, tell: Boolean = true): ListenableWorker.Result =
        TestWorkerBuilder<VvmSyncWorker>(app as Context, Executors.newSingleThreadExecutor(), workDataOf(VvmSyncWorker.KEY_NOTIFY_ON_NEW to tell), runAttemptCount = attempt).build().doWork()

    @Test
    fun aNewMessageIsNotifiedOnce() {
        assertEquals(ListenableWorker.Result.success(), readInTheBackground())
        openMailbox()
        readInTheBackground()
        assertEquals(0, notifications)
        mailbox.receive("111@carrier.example")
        assertEquals(ListenableWorker.Result.success(), readInTheBackground())
        assertEquals(1, notifications)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        readInTheBackground()
        assertEquals(0, notifications)
        mailbox.receive("222@carrier.example")
        readInTheBackground(tell = false)
        assertEquals(0, notifications)
    }

    @Test
    fun anUnreachableMailboxIsTriedAgainAFewTimes() {
        openMailbox()
        mailbox.close()
        assertEquals(ListenableWorker.Result.retry(), readInTheBackground(attempt = 0))
        assertEquals(ListenableWorker.Result.retry(), readInTheBackground(attempt = 3))
        assertEquals(ListenableWorker.Result.failure(), readInTheBackground(attempt = 4))
    }

    @Test
    fun aMessageThatCannotBeDeletedAtTheCarrierStays() {
        openMailbox()
        mailbox.receive("111@carrier.example")
        repository.syncNow()
        val id = repository.getVoicemails().single().id
        mailbox.close()
        assertTrue("the carrier still has it", repository.delete(id).isFailure)
        assertEquals(1, repository.getVoicemails().size)
    }

    @Test
    fun aMessageWithoutSoundIsNewOnlyOnce() {
        openMailbox()
        mailbox.receive("111@carrier.example", audio = null)
        assertEquals(1, repository.syncNow().getOrThrow())
        repository.markAsRead(repository.getVoicemails().single().id, true)
        assertEquals("no longer new", 0, repository.syncNow().getOrThrow())
        assertTrue("still read", repository.getVoicemails().single().isRead)
    }
}

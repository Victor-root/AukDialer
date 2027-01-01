package auk.dialer.vroot.controller.vvm

import android.Manifest
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.telecom.PhoneAccountHandle
import android.telephony.CarrierConfigManager
import android.telephony.TelephonyManager
import android.telephony.VisualVoicemailService
import android.telephony.VisualVoicemailSms
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import auk.dialer.vroot.testing.FakeKeystore
import auk.dialer.vroot.testing.FakeVoicemailProvider
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.lineOf
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowVisualVoicemailSms
import org.robolectric.shadows.ShadowVisualVoicemailTask
import org.robolectric.util.ReflectionHelpers

/** What the app and the carrier say to each other by hidden messages, and what the app keeps of it. */
@RunWith(RobolectricTestRunner::class)
class CarrierMessagesTest {
    private val store get() = VvmCredentialsStore(app)
    private lateinit var voicemails: FakeVoicemailProvider
    private val telephony = shadowOf(app.getSystemService(TelephonyManager::class.java))
    private val sim = PhoneAccountHandle(ComponentName("com.android.phone", "Telephony"), "icc1")

    @Before
    fun setUp() {
        FakeKeystore.install()
        FakeKeystore.loseKeys()
        voicemails = FakeVoicemailProvider.install()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        ReflectionHelpers.setStaticField(AukVisualVoicemailService::class.java, "lastActivationAttemptMs", 0L)
        grant(Manifest.permission.READ_PHONE_STATE, Manifest.permission.SEND_SMS)
        setSubscriptions(subscription(1, 0, "Un", 0))
    }

    private fun fields(vararg values: Pair<String, String>) = Bundle().apply { values.forEach { (key, value) -> putString(key, value) } }

    private fun carrierSays(type: String? = null, destination: String? = null, port: Int = 0, prefix: String? = null, ssl: Boolean? = null, cellular: Boolean? = null, id: Int = 1) {
        val config = PersistableBundle().apply {
            type?.let { putString(CarrierConfigManager.KEY_VVM_TYPE_STRING, it) }
            destination?.let { putString(CarrierConfigManager.KEY_VVM_DESTINATION_NUMBER_STRING, it) }
            if (port != 0) putInt(CarrierConfigManager.KEY_VVM_PORT_NUMBER_INT, port)
            prefix?.let { putString(CarrierConfigManager.KEY_VVM_CLIENT_PREFIX_STRING, it) }
            ssl?.let { putBoolean(CarrierConfigManager.KEY_VVM_SSL_ENABLED_BOOL, it) }
            cellular?.let { putBoolean(CarrierConfigManager.KEY_VVM_CELLULAR_DATA_REQUIRED_BOOL, it) }
        }
        shadowOf(app.getSystemService(CarrierConfigManager::class.java)).setConfigForSubId(id, config)
    }

    // Reading what the carrier answers

    @Test
    fun theMailboxSettingsAreReadFieldByField() {
        val answer = OmtpStatusParser.parseStatus(
            "status",
            fields(
                "st" to "R", "rc" to "0", "sub" to "10", "srv" to "imap.example.org", "ipt" to "143", "smtp_srv" to "smtp.example.org", "spt" to "25",
                "u" to "user", "pw" to "secret", "smtp_u" to "su", "smtp_pw" to "sp", "tui" to "888", "dn" to "999", "lang" to "fr", "g_len" to "30", "vs_len" to "120"
            )
        )
        assertEquals(
            OmtpStatusMessage(ProvisioningState.READY, "0", "10", "imap.example.org", 143, "smtp.example.org", 25, "user", "secret", "su", "sp", "888", "999", "fr", 30, 120),
            answer
        )
        assertTrue(answer!!.hasUsableImapCredentials())
    }

    @Test
    fun anAnswerIsUsableOnlyWithEverythingTheMailboxAsks() {
        val whole = mapOf("st" to "P", "srv" to "imap", "ipt" to "143", "u" to "user", "pw" to "secret")
        fun usable(change: Pair<String, String>) = OmtpStatusParser.parseStatus("STATUS", fields(*(whole + change).toList().toTypedArray()))!!.hasUsableImapCredentials()
        assertTrue(usable("st" to "r "))
        for (lacking in listOf("st" to "N", "st" to "B", "st" to "U", "st" to "", "st" to "X", "srv" to " ", "ipt" to "0", "ipt" to "abc", "u" to "", "pw" to "")) {
            assertFalse("$lacking", usable(lacking))
        }
        assertEquals("the same server sends", "imap", OmtpStatusParser.parseStatus("STATUS", fields(*whole.toList().toTypedArray()))!!.smtpServer)
    }

    @Test
    fun otherMessagesAreNotTakenForSettings() {
        assertNull(OmtpStatusParser.parseStatus("SYNC", fields("st" to "R")))
        assertNull(OmtpStatusParser.parseStatus(null, fields("st" to "R")))
        assertNull(OmtpStatusParser.parseStatus("STATUS", null))
        assertNull(OmtpStatusParser.parseStatus("STATUS", Bundle()))
        assertNull(OmtpSyncParser.parseSync("STATUS", fields("ev" to "NM")))
        assertNull(OmtpSyncParser.parseSync("SYNC", Bundle()))
        assertNull(OmtpSyncParser.parseSync(null, null))
    }

    @Test
    fun aChangeInTheMailboxIsReadAndOnlySomeAreActedOn() {
        assertEquals(
            OmtpSyncMessage(SyncEventType.NEW_MESSAGE, "42", 3, "v", 12),
            OmtpSyncParser.parseSync("sync", fields("ev" to "NM", "id" to "42", "c" to "3", "t" to "v", "l" to "12"))
        )
        val acted = listOf("NM", "nm ", "MBU", "GU", "", "XX").map { OmtpSyncParser.parseSync("SYNC", fields("ev" to it))!!.shouldTriggerSync() }
        assertEquals(listOf(true, true, true, false, false, false), acted)
    }

    // Keeping it

    private val settings = OmtpStatusParser.parseStatus("STATUS", fields("st" to "R", "srv" to "imap", "ipt" to "143", "u" to "user", "pw" to "secret", "g_len" to "30"))!!

    @Test
    fun eachSimsAccessIsKeptAndNoneOfItCanBeReadInTheFiles() {
        store.store(1, settings)
        store.store(12, settings.copy(imapUsername = "other"))
        assertEquals(settings, store.load(1))
        assertEquals("other", store.load(12)!!.imapUsername)
        assertNull(store.load(2))
        assertEquals(listOf(1, 12), store.listProvisionedSubscriptions())
        assertTrue(store.storedAtMs(1)!! in System.currentTimeMillis() - 10_000..System.currentTimeMillis())
        assertNull(store.storedAtMs(2))
        val files = java.io.File(app.dataDir, "shared_prefs").listFiles()!!.filter { "vvm" in it.name }
        assertTrue(files.isNotEmpty() && files.none { file -> file.readText().let { "secret" in it || "user" in it } })
    }

    @Test
    fun aNewAnswerReplacesTheWholeOfTheOneBefore() {
        store.store(1, settings)
        store.store(1, OmtpStatusParser.parseStatus("STATUS", fields("st" to "B"))!!)
        assertEquals(ProvisioningState.BLOCKED, store.load(1)!!.provisioningState)
        assertNull("the old password is gone", store.load(1)!!.imapPassword)
        assertNull(store.load(1)!!.imapPort)
    }

    @Test
    fun anAccessThatCanNoLongerBeReadStartsAfresh() {
        store.store(1, settings)
        FakeKeystore.loseKeys()
        assertNull(store.load(1))
        store.store(1, settings)
        assertEquals("a new answer is kept", settings, store.load(1))
    }

    // What the phone knows of the carrier

    @Test
    fun thePhonesOwnKnowledgeComesFirst() {
        carrierSays(TelephonyManager.VVM_TYPE_OMTP, "21101", 20481, "//OTHER", ssl = true, cellular = true)
        lineOf(1, operator = "20815")
        VvmConfigOverride.save(app, 1, "555", 1)
        val config = VvmCarrierConfig.readAll(app).single()
        assertEquals(listOf("21101", 20481, "//OTHER", true, true), listOf(config.destinationNumber, config.portNumber, config.clientPrefix, config.sslEnabled, config.cellularDataRequired))
        assertEquals(VvmCarrierConfig.Source.PLATFORM, config.source)
        assertTrue(config.canBeProvisioned)
    }

    @Test
    fun aCarrierThePhoneDoesNotKnowIsLookedUpInTheApp() {
        lineOf(1, operator = "20815")
        val free = VvmCarrierConfig.read(app, 1)
        assertEquals(listOf("2051", 5499, "//VVM", true, true), listOf(free.destinationNumber, free.portNumber, free.clientPrefix, free.sslEnabled, free.cellularDataRequired))
        assertEquals(VvmCarrierConfig.Source.BUILT_IN, free.source)
        assertTrue(free.isSupported)
        lineOf(1, operator = "20801")
        assertEquals("21101" to false, VvmCarrierConfig.read(app, 1).run { destinationNumber to sslEnabled })
        fun settingsOf(operator: String): List<Any> {
            lineOf(1, operator = operator)
            return VvmCarrierConfig.read(app, 1).run { listOf(destinationNumber, portNumber, sslEnabled, startTlsUsable, cellularDataRequired) }
        }
        assertEquals(listOf("8082", 0, false, false, true), settingsOf("20610"))
        assertEquals(listOf("7723", 5499, false, true, true), settingsOf("302220"))
        listOf("20820", "20821", "20888").forEach { assertEquals(listOf("22344", 5499, false, true, false), settingsOf(it)) }
        lineOf(1, operator = "99999")
        assertFalse(VvmCarrierConfig.read(app, 1).isSupported)
    }

    @Test
    fun valuesTypedByHandComeBeforeTheAppsOwn() {
        lineOf(1, operator = "20815")
        VvmConfigOverride.save(app, 1, " 555 ", 1234)
        val config = VvmCarrierConfig.read(app, 1)
        assertEquals(listOf("555", 1234, VvmCarrierConfig.Source.MANUAL), listOf(config.destinationNumber, config.portNumber, config.source))
        VvmConfigOverride.clear(app, 1)
        assertEquals("2051", VvmCarrierConfig.read(app, 1).destinationNumber)
    }

    @Test
    fun aCarrierWithAnotherSystemIsNotAskedAnything() {
        carrierSays("vvm_type_cvvm", "21101", 20481)
        lineOf(1)
        val config = VvmCarrierConfig.read(app, 1)
        assertFalse(config.isSupported)
        assertEquals("protocol vvm_type_cvvm not supported", (VvmRequestSender.sendStatus(app, config) as VvmRequestSender.Result.Skipped).reason)
    }

    @Test
    fun withoutThePhonePermissionNoSimIsKnown() {
        shadowApp.denyPermissions(Manifest.permission.READ_PHONE_STATE)
        assertTrue(VvmCarrierConfig.readAll(app).isEmpty())
        assertNull(VvmCarrierConfig.carrierValues(app, 1, CarrierConfigManager.KEY_VVM_TYPE_STRING))
    }

    // Asking the carrier

    private fun asked(operator: String?, ask: (VvmCarrierConfig) -> VvmRequestSender.Result): Triple<String, Int, String> {
        val line = lineOf(1, operator)
        assertEquals(VvmRequestSender.Result.Sent, ask(VvmCarrierConfig.read(app, 1)))
        return line.lastSentVisualVoicemailSmsParams.let { Triple(it.destinationAddress, it.port, it.text) }
    }

    @Test
    fun eachCarrierIsAskedInItsOwnWords() {
        assertEquals(Triple("2051", 5499, "STATUS:pv=13;ct=free.VVM.10;pt=5499;//VVM"), asked("20815") { VvmRequestSender.sendStatus(app, it) })
        assertEquals(Triple("2051", 5499, "Activate:pv=13;ct=free.VVM.10;pt=5499;//VVM"), asked("20815") { VvmRequestSender.sendActivate(app, it) })
        assertEquals(Triple("21101", 20481, "STATUS"), asked("20801") { VvmRequestSender.sendStatus(app, it) })
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", "Some Maker Inc")
        ReflectionHelpers.setStaticField(Build::class.java, "MODEL", "A very long model=name")
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "RELEASE", "16")
        assertEquals("Activate:pv=11;ct=Some_Maker_I.A_very_long_mo.16", asked("20801") { VvmRequestSender.sendActivate(app, it) }.third)
        assertEquals("by plain text", Triple("8082", 0, "STATUS"), asked("20610") { VvmRequestSender.sendStatus(app, it) })
        carrierSays(TelephonyManager.VVM_TYPE_OMTP, "22344", 5000, "//VVM")
        assertEquals("STATUS:pv=13;ct=OMTP;pt=5000;//VVM", asked("20820") { VvmRequestSender.sendStatus(app, it) }.third)
    }

    @Test
    fun aRequestThatCannotGoSaysWhy() {
        val line = lineOf(1, "20815")
        val config = VvmCarrierConfig.read(app, 1)
        assertEquals("carrier declares no destination number", (VvmRequestSender.sendStatus(app, config.copy(destinationNumber = "")) as VvmRequestSender.Result.Skipped).reason)
        shadowApp.denyPermissions(Manifest.permission.SEND_SMS)
        assertEquals("SEND_SMS not granted", (VvmRequestSender.sendStatus(app, config) as VvmRequestSender.Result.Skipped).reason)
        assertNull(line.lastSentVisualVoicemailSmsParams)
    }

    // Hearing the carrier

    private val service by lazy { Robolectric.buildService(AukVisualVoicemailService::class.java).create().get() }

    /** Has the service deal with something, and checks the phone is told once it is done. */
    private fun dealWith(work: (VisualVoicemailService.VisualVoicemailTask) -> Unit) {
        val task = Shadow.newInstanceOf(VisualVoicemailService.VisualVoicemailTask::class.java)
        work(task)
        assertTrue(Shadow.extract<ShadowVisualVoicemailTask>(task).isFinished)
    }

    private fun carrierTexts(prefix: String?, fields: Bundle?, from: PhoneAccountHandle? = sim) {
        val sms = Shadow.newInstanceOf(VisualVoicemailSms::class.java)
        Shadow.extract<ShadowVisualVoicemailSms>(sms).setPhoneAccountHandle(from).setPrefix(prefix).setFields(fields)
        dealWith { service.onSmsReceived(it, sms) }
    }

    private fun simIs(subscriptionId: Int, operator: String? = null) = lineOf(subscriptionId, operator).also {
        telephony.setTelephonyManagerForHandle(sim, app.getSystemService(TelephonyManager::class.java).createForSubscriptionId(subscriptionId))
    }

    private val state get() = voicemails.rows("SELECT phone_account_id, configuration_state, data_channel_state, voicemail_access_uri FROM status")

    @Test
    fun theSettingsTheCarrierTextsAreKeptForItsSim() {
        simIs(1)
        carrierTexts("STATUS", fields("st" to "R", "srv" to "imap", "ipt" to "143", "u" to "user", "pw" to "secret", "tui" to "888"))
        assertTrue(store.load(1)!!.hasUsableImapCredentials())
        assertEquals(listOf(listOf("icc1", "0", "0", "tel:888")), state)
        carrierTexts("STATUS", fields("st" to "B"))
        assertEquals("the same line of the phone's list", listOf(listOf("icc1", "4", "1", "tel:888")), state)
    }

    @Test
    fun aMailboxNotOpenedYetIsAskedForOnceInAWhile() {
        val line = simIs(1, "20815")
        carrierTexts("STATUS", fields("st" to "N"))
        assertEquals("Activate:pv=13;ct=free.VVM.10;pt=5499;//VVM", line.lastSentVisualVoicemailSmsParams.text)
        val again = simIs(1, "20815")
        carrierTexts("STATUS", fields("st" to "N"))
        assertNull(again.lastSentVisualVoicemailSmsParams)
    }

    private val readings get() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(VvmSyncWorker.WORK_AUTO_SYNC).get()

    @Test
    fun aNewMessageHasTheMailboxReadAgain() {
        carrierTexts("SYNC", fields("ev" to "GU"))
        assertTrue(readings.isEmpty())
        carrierTexts("SYNC", fields("ev" to "NM"))
        assertEquals("as soon as there is a network", WorkInfo.State.ENQUEUED, readings.single().state)
    }

    @Test
    fun aMessageOfAnotherKindIsLeftAlone() {
        carrierTexts("MBOX", fields("a" to "b"))
        carrierTexts(null, null)
        assertTrue(readings.isEmpty() && state.isEmpty() && store.listProvisionedSubscriptions().isEmpty())
    }

    @Test
    fun aSimThePhoneNoLongerKnowsBreaksNothing() {
        carrierTexts("STATUS", fields("st" to "R"), from = null)
        assertTrue(store.listProvisionedSubscriptions().isEmpty())
        dealWith { service.onCellServiceConnected(it, sim) }
        dealWith { service.onSimRemoved(it, sim) }
        dealWith { service.onStopped(it) }
    }
}

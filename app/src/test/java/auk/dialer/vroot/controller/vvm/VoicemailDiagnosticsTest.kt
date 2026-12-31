package auk.dialer.vroot.controller.vvm

import android.Manifest
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PersistableBundle
import android.provider.VoicemailContract.Voicemails
import android.telephony.CarrierConfigManager
import android.telephony.TelephonyManager
import androidx.core.content.contentValuesOf
import auk.dialer.vroot.testing.FakeKeystore
import auk.dialer.vroot.testing.FakeVoicemailProvider
import auk.dialer.vroot.testing.Mailbox
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.lineOf
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/** The report a user copies to say why their voicemail does not work: useful, and with nothing personal in it. */
@RunWith(RobolectricTestRunner::class)
class VoicemailDiagnosticsTest {
    @get:Rule
    val mailbox = Mailbox()

    private lateinit var voicemails: FakeVoicemailProvider

    @Before
    fun setUp() {
        FakeKeystore.install()
        voicemails = FakeVoicemailProvider.install()
        grant(Manifest.permission.READ_PHONE_STATE)
        setSubscriptions(subscription(1, 0, "Un", 0))
        lineOf(1)
        setCarrier()
    }

    private fun setCarrier(encrypted: Boolean = false, ownNetwork: Boolean = false) =
        shadowOf(app.getSystemService(CarrierConfigManager::class.java)).setConfigForSubId(1, PersistableBundle().apply {
            putString(CarrierConfigManager.KEY_VVM_TYPE_STRING, TelephonyManager.VVM_TYPE_OMTP)
            putString(CarrierConfigManager.KEY_VVM_DESTINATION_NUMBER_STRING, "21101")
            putBoolean(CarrierConfigManager.KEY_VVM_SSL_ENABLED_BOOL, encrypted)
            putBoolean(CarrierConfigManager.KEY_VVM_CELLULAR_DATA_REQUIRED_BOOL, ownNetwork)
        })

    private fun openMailbox(password: String = Mailbox.PASSWORD) {
        val status = OmtpStatusParser.parseStatus("STATUS", mailbox.settings(password = password))!!
        VvmCredentialsStore(app).store(1, status)
        VvmStatusWriter(app).writeStatus("icc1", "a/b", status)
    }

    private val report get() = VoicemailDiagnostics.build(app)

    private fun assertNothingPersonal(report: String) {
        for (secret in listOf(Mailbox.LOGIN, Mailbox.PASSWORD, "+33711223344", "711223344", "secret-voice")) assertFalse("$secret in:\n$report", secret in report)
    }

    @Test
    fun itTellsAWorkingMailboxFromTheSettingsToTheMessages() {
        openMailbox()
        mailbox.receive("+33711223344@carrier.example", audio = "secret-voice")
        app.contentResolver.insert(Voicemails.CONTENT_URI, contentValuesOf("number" to "+33711223344", "date" to 1L, "source_package" to "org.example.carrier"))
        val report = report
        for (said in listOf(
            "vvmType=vvm_type_omtp supported=true", "destination=21101", "source=platform", "state=READY", "usable=true", "hasUser=true hasPassword=true",
            "route=default", "answer=* OK", "OK over imap", "messages=1 unread=1", "IMAP4rev1", "durationHeader=<none>", "audio/AMR", "config=OK data=OK notif=OK",
            "org.example.carrier offersDownload=false", "1 row(s)", "number=+33*******44"
        )) assertTrue("$said in:\n$report", said.lowercase() in report.lowercase())
        assertNothingPersonal(report)
    }

    @Test
    fun itTellsAnUnreachableMailbox() {
        openMailbox()
        mailbox.close()
        val report = report
        assertTrue(report, "FAILED over imap: MailConnectException" in report && "stopped: ConnectException" in report)
        assertNothingPersonal(report)
    }

    @Test
    fun itTellsARefusedPassword() {
        openMailbox(password = "wrong")
        assertTrue("FAILED over imap: AuthenticationFailedException" in report)
    }

    @Test
    fun itTellsAPhoneWithNothingSetUp() {
        setSubscriptions()
        val report = report
        for (said in listOf("no active subscription", "none stored: the carrier was never asked", "skipped: no credentials", "no status row", "0 rows", "<no message from another app>")) assertTrue("$said in:\n$report", said in report)
    }

    @Test
    fun aPhoneThatRefusesToSayMakesNoReportFail() {
        voicemails.refused = true
        assertEquals(3, Regex("query failed: SecurityException").findAll(report).count())
    }

    // The way to it

    @Test
    fun anEncryptedMailboxIsTriedStepByStepBothWays() {
        setCarrier(encrypted = true)
        openMailbox()
        val report = report
        // This one speaks in the clear, as a carrier's whose settings are wrong.
        for (said in listOf("tls: dns=127.0.0.1", "plain-command: dns=127.0.0.1", "sent=a1 CAPABILITY", "answer=* OK", "FAILED over imaps", "network mtu=")) assertTrue("$said in:\n$report", said in report)
        assertTrue(report, Regex("tls: dns=127.0.0.1 .*tcp=ok .*stopped: SSL").containsMatchIn(report))
        assertNothingPersonal(report)
    }

    @Test
    @Config(shadows = [FakeMobileData::class])
    fun itSaysWhichRouteWasReallyTaken() {
        setCarrier(ownNetwork = true)
        openMailbox()
        FakeMobileData.refusal = null
        FakeMobileData.mobile = null
        report.let { assertTrue(it, "route=default (carrier cellular unavailable)" in it && "over mms: route=default (carrier mms unavailable)" in it && "OK over imap" in it) }
        FakeMobileData.mobile = ShadowNetwork.newInstance(9)
        report.let { assertTrue(it, "route=carrier cellular\n" in it && "over mms: route=carrier mms\n" in it) }
    }

    @Test
    fun itTellsThePhonesOwnNetwork() {
        val networks = app.getSystemService(ConnectivityManager::class.java)
        shadowOf(networks).setNetworkCapabilities(networks.activeNetwork, ShadowNetworkCapabilities.newInstance().also {
            shadowOf(it).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            shadowOf(it).addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        })
        report.let { assertTrue(it, "active=wifi+vpn" in it && "validated=true" in it && "notMetered=false" in it) }
        shadowOf(networks).setActiveNetworkInfo(null)
        assertTrue("no active network" in report)
    }

    @Test
    fun anAccessThatLacksThePasswordIsNotTried() {
        openMailbox(password = "")
        val report = report
        assertTrue(report, "skipped: credentials incomplete" in report && "hasPassword=false" in report && "usable=false" in report)
    }

    @Test
    fun theLineAsAndroidHasItIsToldInItsOwnWords() {
        val status = OmtpStatusParser.parseStatus("STATUS", mailbox.settings())!!
        fun told(state: ProvisioningState): String {
            VvmStatusWriter(app).writeStatus("icc1", "a/b", status.copy(provisioningState = state))
            return report
        }
        assertTrue("config=OK data=OK" in told(ProvisioningState.READY))
        assertTrue("config=NOT_CONFIGURED data=NO_CONNECTION" in told(ProvisioningState.UNKNOWN))
    }

    @Test
    fun itTellsARefusedPasswordWithoutSayingWhose() {
        openMailbox(password = "wrong")
        assertTrue("FAILED over imap: AuthenticationFailedException" in report)
        assertNothingPersonal(report)
    }
}

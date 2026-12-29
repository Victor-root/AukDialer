package auk.dialer.vroot.testing

import android.os.Bundle
import android.telephony.TelephonyManager
import com.icegreen.greenmail.user.GreenMailUser
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowTelephonyManager
import java.io.File
import java.security.KeyStore
import java.util.Date
import java.util.Properties
import javax.activation.DataHandler
import javax.mail.Flags
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.util.ByteArrayDataSource
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/** A carrier's voicemail server, on a port of this machine. An [encrypted] one is certified as [CERTIFIED_NAME] only. */
class Mailbox(private val encrypted: Boolean = false) : ExternalResource() {
    private val server by lazy { GreenMail(ServerSetup(0, "127.0.0.1", if (encrypted) ServerSetup.PROTOCOL_IMAPS else ServerSetup.PROTOCOL_IMAP)) }
    private lateinit var user: GreenMailUser
    val port: Int get() = (if (encrypted) server.imaps else server.imap).port
    private var trustBefore: SSLContext? = null

    override fun before() {
        if (encrypted) {
            trustBefore = SSLContext.getDefault()
            SSLContext.setDefault(trustOfItsCertificate)
        }
        open()
    }

    fun open() {
        server.start()
        user = server.setUser("line@carrier.example", LOGIN, PASSWORD)
    }

    override fun after() {
        close()
        trustBefore?.let(SSLContext::setDefault)
    }

    /** As when the phone has no network. */
    fun close() = server.stop()

    fun receive(from: String?, audio: String? = "AMR", seconds: Int? = 12, sentAt: Date? = Date(1_700_000_000_000), type: String = "audio/amr") {
        val message = MimeMessage(Session.getInstance(Properties()))
        if (from != null) message.setFrom(InternetAddress(from, false))
        sentAt?.let(message::setSentDate)
        val text = MimeBodyPart().apply { setText("You have a message") }
        val voice = audio?.let {
            MimeBodyPart().apply {
                dataHandler = DataHandler(ByteArrayDataSource(it.toByteArray(), type))
                if (seconds != null) setHeader("Content-Duration", "$seconds")
            }
        }
        message.setContent(MimeMultipart(*listOfNotNull(text, voice).toTypedArray()))
        message.saveChanges()
        user.deliver(message)
    }

    /** A message as the carrier's server writes it, [text] being the whole of it. */
    fun receiveRaw(text: String) =
        user.deliver(MimeMessage(Session.getInstance(Properties()), text.trimIndent().replace("\n", "\r\n").byteInputStream()))

    private val inbox get() = server.managers.imapHostManager.getInbox(user)
    val count: Int get() = inbox.messageCount
    val read: List<Boolean> get() = inbox.messages.map { it.flags.contains(Flags.Flag.SEEN) }

    /** The settings of this mailbox as the carrier texts them, in OMTP's own fields. */
    fun settings(state: String = "R", password: String = PASSWORD, server: String = "127.0.0.1") = Bundle().apply {
        mapOf("st" to state, "rc" to "0", "srv" to server, "ipt" to "$port", "u" to LOGIN, "pw" to password, "tui" to "888").forEach(::putString)
    }

    companion object {
        const val LOGIN = "0612345678"
        const val PASSWORD = "1234"
        const val CERTIFIED_NAME = "localhost"

        /** Trusts the certificate the servers show, made once: they keep the first they are given. */
        private val trustOfItsCertificate: SSLContext by lazy {
            val file = File.createTempFile("mailbox", ".p12").apply { delete(); deleteOnExit() }
            val made = ProcessBuilder(
                "${System.getProperty("java.home")}/bin/keytool", "-genkeypair", "-keyalg", "RSA", "-alias", "mailbox", "-dname", "CN=$CERTIFIED_NAME",
                "-ext", "san=dns:$CERTIFIED_NAME", "-storetype", "PKCS12", "-keystore", file.path, "-storepass", "mailbox"
            ).redirectErrorStream(true).start()
            check(made.waitFor() == 0) { made.inputStream.bufferedReader().readText() }
            System.setProperty("greenmail.tls.keystore.file", file.path)
            System.setProperty("greenmail.tls.keystore.password", "mailbox")
            val certificate = KeyStore.getInstance(file, "mailbox".toCharArray()).getCertificate("mailbox")
            val trusted = KeyStore.getInstance("PKCS12").apply { load(null, null); setCertificateEntry("mailbox", certificate) }
            val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trusted) }
            SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
        }
    }
}

/** What the phone knows of the SIM [subscriptionId] alone, for the test to set and to read. */
fun lineOf(subscriptionId: Int, operator: String? = null): ShadowTelephonyManager {
    val whole = shadowOf(app.getSystemService(TelephonyManager::class.java))
    val line = Shadow.newInstanceOf(TelephonyManager::class.java)
    whole.setTelephonyManagerForSubscriptionId(subscriptionId, line)
    return shadowOf(line).apply {
        setNetworkSpecifier("$subscriptionId")
        if (operator != null) setSimOperator(operator)
    }
}

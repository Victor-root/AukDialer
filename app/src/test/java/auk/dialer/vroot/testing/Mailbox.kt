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

/** A carrier's voicemail server, on a port of this machine. */
class Mailbox : ExternalResource() {
    private val server = GreenMail(ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP))
    private lateinit var user: GreenMailUser
    val port: Int get() = server.imap.port

    override fun before() = open()

    fun open() {
        server.start()
        user = server.setUser("line@carrier.example", LOGIN, PASSWORD)
    }

    override fun after() = close()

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
    fun settings(state: String = "R", password: String = PASSWORD) = Bundle().apply {
        mapOf("st" to state, "rc" to "0", "srv" to "127.0.0.1", "ipt" to "$port", "u" to LOGIN, "pw" to password, "tui" to "888").forEach(::putString)
    }

    companion object {
        const val LOGIN = "0612345678"
        const val PASSWORD = "1234"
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

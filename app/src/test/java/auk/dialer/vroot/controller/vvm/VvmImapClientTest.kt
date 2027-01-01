package auk.dialer.vroot.controller.vvm

import auk.dialer.vroot.controller.vvm.VvmImapClient.FetchedMessage
import auk.dialer.vroot.controller.vvm.VvmImapClient.FlagUpdateResult
import auk.dialer.vroot.controller.vvm.VvmImapClient.SyncResult
import auk.dialer.vroot.testing.Mailbox
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What is read from a carrier's mailbox, whichever way its server writes the messages. */
@RunWith(RobolectricTestRunner::class)
class VvmImapClientTest {
    @get:Rule val mailbox = Mailbox()

    private val access get() = OmtpStatusParser.parseStatus("STATUS", mailbox.settings())!!
    private fun client(change: OmtpStatusMessage.() -> OmtpStatusMessage = { this }) = VvmImapClient(access.change(), useImaps = false)

    /** All the messages of the mailbox, as the app gets them. */
    private fun read(known: Set<String> = emptySet()): List<FetchedMessage> = buildList {
        val result = client().syncNewMessages({ it in known }) { add(it) }
        assertTrue("$result", result is SyncResult.Success)
    }
    private val FetchedMessage.audio get() = audioBytes?.decodeToString()

    @Test
    fun anAccessThatLacksAnythingAsksNoServer() {
        for (client in listOf(client { copy(imapServer = " ") }, client { copy(imapPort = 0) }, client { copy(imapUsername = null) }, client { copy(imapPassword = "") })) {
            assertEquals(SyncResult.Failed("BadConfig", "credentials incomplete", 0), client.syncNewMessages({ false }) { true })
            assertEquals(FlagUpdateResult.Failed("BadConfig", "credentials incomplete"), client.setSeenFlag(1, true))
            assertEquals(FlagUpdateResult.Failed("BadConfig", "credentials incomplete"), client.deleteMessage(1))
            assertEquals("credentials incomplete", client.inspect().error)
        }
    }

    @Test
    fun anEmptyMailboxIsReadToo() {
        assertEquals(SyncResult.Success(0, 0, 0), client().syncNewMessages({ false }) { true })
        assertEquals(null, client().inspect().newestMessageShape)
    }

    /** The mailbox behind a server that offers to encrypt the connection, then refuses to. */
    private fun offeringABrokenEncryption(port: Int): ServerSocket {
        val front = ServerSocket(0)
        thread(isDaemon = true) {
            while (true) {
                val phone = runCatching { front.accept() }.getOrNull() ?: break
                val server = Socket("127.0.0.1", port)
                val answers = phone.getOutputStream()
                thread(isDaemon = true) {
                    runCatching {
                        server.getInputStream().bufferedReader().forEachLine {
                            val line = if (it.startsWith("* CAPABILITY")) "$it STARTTLS" else it
                            answers.write("$line\r\n".toByteArray())
                        }
                    }
                    phone.close()
                }
                thread(isDaemon = true) {
                    runCatching {
                        phone.getInputStream().bufferedReader().forEachLine {
                            if (it.endsWith("STARTTLS")) answers.write("${it.substringBefore(' ')} BAD broken\r\n".toByteArray())
                            else server.getOutputStream().write("$it\r\n".toByteArray())
                        }
                    }
                    server.close()
                }
            }
        }
        return front
    }

    @Test
    fun anEncryptionKnownToBeBrokenIsNotTried() {
        mailbox.receive("+33612345678")
        offeringABrokenEncryption(access.imapPort!!).use { front ->
            val behind = access.copy(imapPort = front.localPort)
            assertFalse(VvmImapClient(behind, useImaps = false).inspect().connected)
            assertEquals(1, VvmImapClient(behind, useImaps = false, startTlsUsable = false).inspect().messageCount)
        }
    }

    @Test
    fun theVoiceIsFoundHoweverDeepItIs() {
        mailbox.receiveRaw(
            """
            From: +33612345678@carrier.example
            Date: Tue, 14 Nov 2023 22:13:20 +0000
            Content-Type: multipart/mixed; boundary=outer

            --outer
            Content-Type: multipart/voice-message; boundary=inner

            --inner
            Content-Type: text/plain

            Hello
            --inner
            Content-Type: audio/amr; name=message.amr
            Content-Transfer-Encoding: base64

            REVFUA==
            --inner--
            --outer--
            """
        )
        val message = read().single()
        assertEquals("DEEP", message.audio)
        assertEquals("audio/amr", message.audioContentType)
        assertEquals("+33612345678", message.fromAddress)
        assertEquals(1_700_000_000_000, message.sentDateMs)
    }

    @Test
    fun aMessageMayBeNothingButTheVoice() {
        mailbox.receiveRaw(
            """
            From: 0612345678
            Content-Type: AUDIO/wav
            Content-Transfer-Encoding: base64
            X-CNS-Voice-Message-Length: 7

            V0FW
            """
        )
        val message = read().single()
        assertEquals("WAV", message.audio)
        assertEquals("AUDIO/wav", message.audioContentType)
        assertEquals("its length is in the carrier's own words", 7, message.durationSeconds)
        assertEquals("0612345678", message.fromAddress)
    }

    @Test
    fun ofTwoVoicesTheFirstThatHoldsSomethingIsTaken() {
        mailbox.receiveRaw(
            """
            From: 0612345678@carrier.example
            Content-Type: multipart/mixed; boundary=b

            --b
            Content-Type: audio/amr

            --b
            Content-Type: audio/3gpp

            SECOND
            --b
            Content-Type: audio/amr

            THIRD
            --b--
            """
        )
        assertEquals("SECOND", read().single().run { audio?.trim() })
    }

    @Test
    fun aMessageWithoutAVoiceIsStillAMessage() {
        mailbox.receive("0612345678@carrier.example", audio = null)
        val message = read().single()
        assertEquals(null, message.audio)
        assertEquals(null, message.audioContentType)
        assertEquals("0612345678", message.fromAddress)
    }

    @Test
    fun theLengthIsReadFromTheMessageOrElseFromTheVoice() {
        fun told(header: String, partHeader: String) = mailbox.receiveRaw(
            "From: 0612345678\n${header}Content-Type: multipart/mixed; boundary=b\n\n--b\n${partHeader}Content-Type: audio/amr\n\nAMR\n--b--\n"
        )
        told("X-Voice-Message-Length: 31\n", "Content-Duration: 12\n")
        told("Content-Duration: 0\n", "Content-Duration: 12\n")
        told("X-Content-Duration: 42 sec\n", "")
        told("Content-Duration: long\n", "")
        told("", "")
        assertEquals(listOf(31, 12, 42, null, null), read().map { it.durationSeconds })
    }

    @Test
    fun aMessageWithoutADateIsFromWhenItCame() {
        mailbox.receive("0612345678@carrier.example", sentAt = null)
        val ago = abs(System.currentTimeMillis() - read().single().sentDateMs!!)
        assertTrue("$ago ms", ago < 60_000)
    }

    @Test
    fun aHiddenCallerHasNoAddress() {
        mailbox.receive(from = null)
        mailbox.receiveRaw("From:\nContent-Type: text/plain\n\nHello\n")
        assertEquals(listOf(null, null), read().map { it.fromAddress })
        assertEquals("+33612345678", VvmImapClient.callerNumber(" +33612345678@carrier.example"))
        assertEquals(null, VvmImapClient.callerNumber(null))
    }

    @Test
    fun whatIsKnownIsLeftOutAndWhatCouldNotBeStoredIsNotCounted() {
        repeat(4) { mailbox.receive("061234567$it@carrier.example") }
        val uids = read().map { it.serverUid }
        assertEquals("each its own", 4, uids.distinct().size)
        assertEquals(uids.drop(1), read(known = setOf(uids[0])).map { it.serverUid })
        val asked = mutableListOf<String>()
        val result = client().syncNewMessages({ it == uids[0] }) { message ->
            asked += message.serverUid
            when (message.serverUid) {
                uids[1] -> error("no room left")
                uids[2] -> false
                else -> true
            }
        }
        assertEquals("one that fails does not stop the others", uids.drop(1), asked)
        assertEquals(SyncResult.Success(total = 4, written = 1, skipped = 1), result)
    }

    @Test
    fun readingTheMailboxLeavesItsMessagesUnheard() {
        mailbox.receive("0612345678@carrier.example")
        read()
        client().inspect()
        assertEquals("the carrier's own menu would say so", listOf(false), mailbox.read)
    }

    @Test
    fun aMessageIsMarkedHeardOrNotAndDeletedAlone() {
        repeat(3) { mailbox.receive("061234567$it@carrier.example") }
        val uids = read().map { it.serverUid.toLong() }
        assertEquals(FlagUpdateResult.Success, client().setSeenFlag(uids[1], true))
        assertEquals(listOf(false, true, false), mailbox.read)
        assertEquals(FlagUpdateResult.Success, client().setSeenFlag(uids[1], false))
        assertEquals(listOf(false, false, false), mailbox.read)
        assertEquals(FlagUpdateResult.Success, client().deleteMessage(uids[0]))
        assertEquals(uids.drop(1), read().map { it.serverUid.toLong() })
    }

    @Test
    fun aMessageGoneFromTheServerIsSaidSoUnlessItWasToGo() {
        mailbox.receive("0612345678@carrier.example")
        assertEquals(FlagUpdateResult.Failed("IllegalStateException", "No message on server with UID 987"), client().setSeenFlag(987, true))
        assertEquals(FlagUpdateResult.Success, client().deleteMessage(987))
        assertEquals(1, mailbox.count)
    }

    @Test
    fun aWrongPasswordOrNoServerIsToldApart() {
        fun failure(client: VvmImapClient) = (client.syncNewMessages({ false }) { true } as SyncResult.Failed).errorType
        assertEquals("AuthenticationFailedException", failure(client { copy(imapPassword = "0000") }))
        assertEquals("AuthenticationFailedException", (client { copy(imapPassword = "0000") }.deleteMessage(1) as FlagUpdateResult.Failed).errorType)
        val client = client()
        mailbox.close()
        assertEquals("MailConnectException", failure(client))
        assertEquals("MailConnectException", (client.setSeenFlag(1, true) as FlagUpdateResult.Failed).errorType)
        val inspection = client.inspect()
        assertFalse(inspection.connected)
        assertTrue("${inspection.error}", "MailConnectException" in inspection.error!! && "ConnectException" in inspection.error!!)
    }

    @Test
    fun aMailboxSaidToBeEncryptedIsNeverReadInTheClear() {
        mailbox.receive("0612345678@carrier.example")
        val client = VvmImapClient(access, useImaps = true)
        val result = client.syncNewMessages({ false }) { true }
        assertTrue("$result", result is SyncResult.Failed)
        assertEquals("imaps", client.inspect().run { assertFalse(connected); protocol })
    }

    @Test
    fun theReportTellsTheShapeOfTheNewestMessageAndNoneOfItsWords() {
        mailbox.receive("0699999999@carrier.example", audio = "older")
        mailbox.receive("0612345678@carrier.example", audio = "secret-voice")
        val seen = client().inspect()
        assertTrue(seen.connected)
        assertEquals("imap", seen.protocol)
        assertEquals(2 to 2, seen.messageCount to seen.unseenCount)
        assertTrue("${seen.capabilities}", "IMAP4rev1" in seen.capabilities && "COMPRESS=DEFLATE" !in seen.capabilities)
        val shape = seen.newestMessageShape!!
        for (part in listOf("From", "multipart/mixed", "text/plain", "audio/amr", "(2)")) assertTrue("$part in $shape", shape.contains(part, ignoreCase = true))
        for (secret in listOf("0612345678", "carrier.example", "secret-voice", "You have")) assertFalse("$secret in $shape", secret in shape)
    }

    @Test
    fun aBadlyWrittenSenderOnlyLosesTheNumber() {
        mailbox.receiveRaw("From: <@carrier.example>\nContent-Type: audio/amr\n\nAMR\n")
        val message = read().single()
        assertEquals("AMR", message.audio?.trim())
        assertNull(message.fromAddress)
    }
}

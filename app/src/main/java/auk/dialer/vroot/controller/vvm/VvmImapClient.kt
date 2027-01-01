package auk.dialer.vroot.controller.vvm

import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.noted
import com.sun.mail.imap.IMAPFolder
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.mail.FetchProfile
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.Store
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart

/**
 * IMAP client for the carrier voicemail mailbox, configured from the
 * per-subscription credentials shipped in the OMTP STATUS reply.
 *
 * Every call here is blocking I/O: callers MUST run on a background thread.
 * This class never spawns threads of its own.
 */
/**
 * [useImaps] is true when the mailbox expects TLS from the first byte ("imaps", usually port 993),
 * false for plaintext IMAP with optional STARTTLS. STATUS replies don't say, the carrier config does.
 */
class VvmImapClient(
    private val credentials: OmtpStatusMessage,
    private val useImaps: Boolean,
    private val startTlsUsable: Boolean = true,
) {

    constructor(credentials: OmtpStatusMessage, config: VvmCarrierConfig) :
        this(credentials, config.sslEnabled, config.startTlsUsable)

    /**
     * One decoded IMAP message. [audioBytes] holds the first MIME part whose
     * Content-Type starts with "audio", or null when the message carries none.
     */
    data class FetchedMessage(
        val serverUid: String,
        val fromAddress: String?,
        val sentDateMs: Long?,
        val durationSeconds: Int?,
        val audioBytes: ByteArray?,
        val audioContentType: String?,
    )

    sealed class SyncResult {
        data class Success(val total: Int, val written: Int, val skipped: Int) : SyncResult()
        data class Failed(val errorType: String, val errorMessage: String, val partialWritten: Int) : SyncResult()
    }

    sealed class FlagUpdateResult {
        object Success : FlagUpdateResult()
        data class Failed(val errorType: String, val errorMessage: String) : FlagUpdateResult()
    }

    /**
     * What a carrier's server looks like from here. Used to report an unfamiliar
     * carrier's behaviour without shipping its mailbox contents anywhere.
     */
    data class ServerInspection(
        val connected: Boolean,
        val protocol: String,
        val error: String?,
        val capabilities: List<String>,
        val messageCount: Int,
        val unseenCount: Int,
        val newestMessageShape: String?,
    )

    /**
     * Connects and describes the server: advertised capabilities, and the shape
     * of the newest message's MIME tree.
     *
     * Internal, and only the debug variant calls it: the point is to diagnose
     * carriers nobody here can test against, and it deliberately runs through
     * the same connection setup as the real sync so a passing report cannot
     * disagree with what the app actually does.
     *
     * Nothing identifying leaves this method. Part sizes and content types are
     * structural, header names are reported without their values, and no audio
     * or address is read.
     */
    internal fun inspect(): ServerInspection {
        val (server, port, username, password) = imapEndpoint()
            ?: return ServerInspection(
                connected = false,
                protocol = protocolStoreName,
                error = "credentials incomplete",
                capabilities = emptyList(),
                messageCount = 0,
                unseenCount = 0,
                newestMessageShape = null,
            )

        var store: Store? = null
        var inbox: Folder? = null
        return try {
            val session = Session.getInstance(imapProperties(server, port))
            store = session.getStore(protocolStoreName)
            store.connect(server, port, username, password)
            val capabilities = PROBED_CAPABILITIES.filter { capability ->
                runCatching { (store as? com.sun.mail.imap.IMAPStore)?.hasCapability(capability) }
                    .getOrNull() == true
            }
            inbox = store.getFolder("INBOX")
            inbox.open(Folder.READ_ONLY)
            val total = inbox.messageCount
            val unseen = runCatching { inbox.unreadMessageCount }.getOrDefault(0)
            val shape = if (total > 0) {
                runCatching { describeShape(inbox.getMessage(total)) }.getOrNull()
            } else {
                null
            }
            ServerInspection(true, protocolStoreName, null, capabilities, total, unseen, shape)
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
            ServerInspection(
                connected = false,
                protocol = protocolStoreName,
                // The cause says which step gave up, the library's own message rarely does.
                error = "${e.javaClass.simpleName}: ${e.message ?: "<no message>"}" +
                    (e.cause?.let { " (${it.javaClass.simpleName}: ${it.message})" } ?: ""),
                capabilities = emptyList(),
                messageCount = 0,
                unseenCount = 0,
                newestMessageShape = null,
            )
        } finally {
            closeSilently(inbox, store)
        }
    }

    /** Header names and part types only, never a header value. */
    private fun describeShape(message: javax.mail.Message): String = buildString {
        val headerNames = runCatching {
            val names = mutableSetOf<String>()
            val iterator = message.allHeaders
            while (iterator.hasMoreElements()) names += iterator.nextElement().name
            names.sorted()
        }.getOrDefault(emptyList())
        append("headers=[").append(headerNames.joinToString(",")).append(']')

        val duration = DURATION_HEADERS.firstOrNull { header ->
            runCatching { message.getHeader(header)?.isNotEmpty() == true }.getOrDefault(false)
        }
        append(" durationHeader=").append(duration ?: "<none>")
        append(" tree=")
        appendPartTree(message, depth = 0)
    }

    private fun StringBuilder.appendPartTree(part: Part, depth: Int) {
        if (depth > MAX_MIME_DEPTH) return
        val contentType = (part.contentType ?: "").trim().substringBefore(';').trim()
        val size = runCatching { part.size }.getOrDefault(-1)
        append("[d").append(depth).append(' ').append(contentType).append(' ').append(size).append(']')
        if (contentType.startsWith("multipart/", ignoreCase = true)) {
            val content = runCatching { part.content }.getOrNull()
            if (content is Multipart) {
                append('(').append(content.count).append(')')
                for (i in 0 until content.count) {
                    appendPartTree(content.getBodyPart(i), depth + 1)
                }
            }
        }
    }

    /**
     * Walks INBOX, skips every UID [isAlreadyKnown] reports as persisted, and
     * hands each other one to [onNewMessage], which returns true when it was
     * not known before and is now stored.
     */
    fun syncNewMessages(
        isAlreadyKnown: (serverUid: String) -> Boolean,
        onNewMessage: (FetchedMessage) -> Boolean,
    ): SyncResult {
        val (server, port, username, password) = imapEndpoint()
            ?: return SyncResult.Failed("BadConfig", "credentials incomplete", 0)

        var store: Store? = null
        var inbox: IMAPFolder? = null
        var totalSeen = 0
        var written = 0
        var skipped = 0
        return try {
            val session = Session.getInstance(imapProperties(server, port))
            store = session.getStore(protocolStoreName)
            store.connect(server, port, username, password)
            inbox = (store.getFolder("INBOX") ?: throw IllegalStateException("INBOX folder unavailable")) as IMAPFolder
            inbox.open(Folder.READ_ONLY)
            val messages = inbox.messages ?: emptyArray()
            totalSeen = messages.size
            if (messages.isNotEmpty()) {
                val profile = FetchProfile().apply {
                    add(FetchProfile.Item.ENVELOPE)
                    add(FetchProfile.Item.CONTENT_INFO)
                    add(FetchProfile.Item.FLAGS)
                    add(UIDFolder.FetchProfileItem.UID)
                    // Pre-fetch the full body so reading parts needs no second
                    // roundtrip: some carrier servers hang up between commands.
                    add(IMAPFolder.FetchProfileItem.MESSAGE)
                }
                inbox.fetch(messages, profile)
                for (message in messages) {
                    val uid = try {
                        inbox.getUID(message).toString()
                    } catch (e: Exception) {
                        Journal.failed(e) { "voicemail" }
                        // Without a UID we cannot dedupe safely, so skip it.
                        continue
                    }
                    if (isAlreadyKnown(uid)) {
                        skipped++
                        continue
                    }
                    val fetched = try {
                        decodeMessage(message, uid)
                    } catch (e: Exception) {
                        Journal.failed(e) { "voicemail" }
                        continue
                    }
                    val persisted = try {
                        onNewMessage(fetched)
                    } catch (e: Exception) {
                        Journal.failed(e) { "voicemail" }
                        false
                    }
                    if (persisted) written++
                }
            }
            SyncResult.Success(totalSeen, written, skipped)
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
            SyncResult.Failed(e.javaClass.simpleName, e.message ?: "<no message>", written)
        } finally {
            closeSilently(inbox, store)
        }
    }

    private fun decodeMessage(message: javax.mail.Message, uid: String): FetchedMessage {
        // A badly written address loses the caller, not the message.
        val sender = runCatching { message.from }.noted { "voicemail" }.getOrNull()?.firstOrNull()
        val from = callerNumber((sender as? InternetAddress)?.address ?: sender?.toString())
        // Carriers populate either sent-date or received-date; fall back to now
        // so the row never lands on the epoch.
        val dateMs = message.sentDate?.time
            ?: message.receivedDate?.time
            ?: System.currentTimeMillis()
        var durationSeconds = parseDurationSeconds(message)

        val audio = try {
            extractAudioFromPart(message, depth = 0)
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
            null
        }
        if (durationSeconds == null && audio != null) {
            durationSeconds = audio.duration
        }

        return FetchedMessage(
            serverUid = uid,
            fromAddress = from,
            sentDateMs = dateMs,
            durationSeconds = durationSeconds,
            audioBytes = audio?.bytes,
            audioContentType = audio?.mime,
        )
    }

    private data class ExtractedAudio(val bytes: ByteArray, val mime: String, val duration: Int?)

    /** Depth-first walk of the MIME tree; the first non-empty audio part wins. */
    private fun extractAudioFromPart(part: Part, depth: Int): ExtractedAudio? {
        if (depth > MAX_MIME_DEPTH) return null
        val ctNoParams = (part.contentType ?: "").trim().substringBefore(';').trim()

        if (ctNoParams.startsWith("audio/", ignoreCase = true)) {
            val bytes = readPartBytesWithFallback(part)
            if (bytes.isNotEmpty()) {
                return ExtractedAudio(bytes, ctNoParams, parseDurationSeconds(part))
            }
            return null
        }

        if (ctNoParams.startsWith("multipart/", ignoreCase = true)) {
            val content = try {
                part.content
            } catch (e: Exception) {
                Journal.failed(e) { "voicemail" }
                null
            }
            if (content is Multipart) {
                for (i in 0 until content.count) {
                    extractAudioFromPart(content.getBodyPart(i), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    private fun readPartBytesWithFallback(part: Part): ByteArray {
        // Preferred path: Jakarta Mail hands back the body already decoded from
        // base64 / quoted-printable.
        runCatching {
            ByteArrayOutputStream().use { out ->
                part.inputStream.use { it.copyTo(out) }
                val bytes = out.toByteArray()
                if (bytes.isNotEmpty()) return bytes
            }
        }

        // Fallback for servers whose declared encoding trips the decoder: read
        // the raw stream and decode base64 ourselves.
        if (part is MimeBodyPart) {
            runCatching {
                ByteArrayOutputStream().use { out ->
                    part.rawInputStream.use { it.copyTo(out) }
                    val raw = out.toByteArray()
                    if (raw.isEmpty()) return@runCatching
                    val decoded = when (part.encoding?.lowercase()?.trim() ?: "") {
                        "base64" -> runCatching {
                            android.util.Base64.decode(raw, android.util.Base64.DEFAULT)
                        }.getOrNull() ?: ByteArray(0)
                        else -> raw
                    }
                    if (decoded.isNotEmpty()) return decoded
                }
            }
        }
        return ByteArray(0)
    }

    private fun parseDurationSeconds(part: Part): Int? {
        for (header in DURATION_HEADERS) {
            val values = try {
                part.getHeader(header)
            } catch (e: Exception) {
                Journal.failed(e) { "voicemail" }
                null
            }
            val raw = values?.firstOrNull()?.trim() ?: continue
            val parsed = raw.toIntOrNull() ?: raw.filter { it.isDigit() }.toIntOrNull()
            if (parsed != null && parsed > 0) return parsed
        }
        return null
    }

    private data class ImapEndpoint(val server: String, val port: Int, val username: String, val password: String)

    private fun imapEndpoint(): ImapEndpoint? {
        val server = credentials.imapServer?.takeIf { it.isNotBlank() } ?: return null
        val port = credentials.imapPort?.takeIf { it > 0 } ?: return null
        val username = credentials.imapUsername?.takeIf { it.isNotBlank() } ?: return null
        val password = credentials.imapPassword?.takeIf { it.isNotBlank() } ?: return null
        return ImapEndpoint(server, port, username, password)
    }

    private val protocolStoreName: String
        get() = if (useImaps) "imaps" else "imap"

    private fun imapProperties(server: String, port: Int): Properties {
        val prefix = if (useImaps) "mail.imaps" else "mail.imap"
        return Properties().apply {
            put("$prefix.host", server)
            put("$prefix.port", port.toString())
            put("$prefix.connectiontimeout", CONNECT_TIMEOUT_MS.toString())
            put("$prefix.timeout", READ_TIMEOUT_MS.toString())
            put("$prefix.writetimeout", READ_TIMEOUT_MS.toString())
            if (useImaps) {
                // The library leaves it off: any server with a certificate of its own would be
                // given the login and password.
                put("$prefix.ssl.checkserveridentity", "true")
            } else {
                // Plaintext IMAP: try STARTTLS opportunistically. If the server
                // doesn't advertise it, the library proceeds in cleartext,
                // matching the transport the carrier declared.
                put("$prefix.starttls.enable", startTlsUsable.toString())
            }
            // Jakarta Mail's own AUTHENTICATE PLAIN / LOGIN implementations,
            // which is what carrier mailboxes expect.
            put("$prefix.auth.plain.disable", "false")
            put("$prefix.auth.login.disable", "false")
            // SASL stays off on purpose. Routing auth through it makes Jakarta
            // Mail call javax.security.sasl, whose mechanism providers Android
            // does not ship, so every login fails with "SASL authentication
            // failed" no matter how good the credentials are.
            put("$prefix.sasl.enable", "false")
            // Carriers rarely support COMPRESS=DEFLATE and probing costs a slow
            // round-trip.
            put("$prefix.compress.enable", "false")
        }
    }

    /**
     * Sets or clears \Seen on the message with [serverUid]. Without this the
     * carrier's phone menu keeps announcing messages the user already played
     * here as new.
     */
    fun setSeenFlag(serverUid: Long, seen: Boolean): FlagUpdateResult {
        return runImapWriteAction(expungeOnClose = false) { inbox ->
            val message = inbox.getMessageByUID(serverUid)
                ?: throw IllegalStateException("No message on server with UID $serverUid")
            inbox.setFlags(arrayOf(message), Flags(Flags.Flag.SEEN), seen)
        }
    }

    /** Flags [serverUid] \Deleted and expunges on close, so it is really gone. One already gone is no failure. */
    fun deleteMessage(serverUid: Long): FlagUpdateResult {
        return runImapWriteAction(expungeOnClose = true) { inbox ->
            inbox.getMessageByUID(serverUid)?.let { inbox.setFlags(arrayOf(it), Flags(Flags.Flag.DELETED), true) }
        }
    }

    private fun runImapWriteAction(
        expungeOnClose: Boolean,
        action: (IMAPFolder) -> Unit,
    ): FlagUpdateResult {
        val (server, port, username, password) = imapEndpoint()
            ?: return FlagUpdateResult.Failed("BadConfig", "credentials incomplete")

        var store: Store? = null
        var inbox: IMAPFolder? = null
        return try {
            val session = Session.getInstance(imapProperties(server, port))
            store = session.getStore(protocolStoreName)
            store.connect(server, port, username, password)
            inbox = (store.getFolder("INBOX") ?: throw IllegalStateException("INBOX folder unavailable")) as IMAPFolder
            inbox.open(Folder.READ_WRITE)
            action(inbox)
            FlagUpdateResult.Success
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
            FlagUpdateResult.Failed(e.javaClass.simpleName, e.message ?: "<no message>")
        } finally {
            try {
                inbox?.takeIf { it.isOpen }?.close(expungeOnClose)
            } catch (e: Exception) {
                Journal.failed(e) { "voicemail" }
            }
            try {
                store?.takeIf { it.isConnected }?.close()
            } catch (e: Exception) {
                Journal.failed(e) { "voicemail" }
            }
        }
    }

    private fun closeSilently(inbox: Folder?, store: Store?) {
        try {
            inbox?.takeIf { it.isOpen }?.close(false)
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
        }
        try {
            store?.takeIf { it.isConnected }?.close()
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
        }
    }

    companion object {
        /**
         * The caller's number out of an OMTP sender address. Carriers send the
         * caller as an address ("+33612345678@o.fr"), where the dialer and the
         * other voicemail apps keep the number alone.
         */
        fun callerNumber(address: String?): String? =
            address?.substringBefore('@')?.trim()?.takeIf { it.isNotEmpty() }

        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_MIME_DEPTH = 10

        /**
         * Asked about one by one because the library exposes no way to list
         * them. Covers the authentication schemes a carrier might demand and
         * the extensions that change how deletion behaves.
         */
        private val PROBED_CAPABILITIES = listOf(
            // Baseline ones first: a server answering none of these means the
            // probe found nothing, rather than the server being minimal.
            "IMAP4rev1",
            "IMAP4",
            "STARTTLS",
            "LOGINDISABLED",
            "AUTH=PLAIN",
            "AUTH=LOGIN",
            "AUTH=CRAM-MD5",
            "AUTH=DIGEST-MD5",
            "AUTH=XOAUTH2",
            "AUTH=OAUTHBEARER",
            "UIDPLUS",
            "IDLE",
            "NAMESPACE",
            "COMPRESS=DEFLATE",
        )

        private val DURATION_HEADERS = listOf(
            "Content-Duration",
            "X-Content-Duration",
            "X-Voice-Message-Length",
            "X-CNS-Voice-Message-Length",
        )
    }
}

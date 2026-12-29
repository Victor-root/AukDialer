package auk.dialer.vroot.controller.vvm

import auk.dialer.vroot.controller.vvm.VvmImapClient.FlagUpdateResult
import auk.dialer.vroot.controller.vvm.VvmImapClient.SyncResult
import auk.dialer.vroot.testing.Mailbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode

/** A mailbox read over an encrypted connection: only the server the carrier named is given the password. */
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF) // The test server asks for ciphers Android's own library has dropped.
class EncryptedMailboxTest {
    @get:Rule val mailbox = Mailbox(encrypted = true)

    private fun reaching(server: String) =
        VvmImapClient(OmtpStatusParser.parseStatus("STATUS", mailbox.settings(server = server))!!, useImaps = true)

    @Before
    fun aMessageWaits() = mailbox.receive("0612345678@carrier.example")

    @Test
    fun theServerWhoseNameIsOnItsCertificateIsRead() {
        assertEquals(SyncResult.Success(1, 1, 0), reaching(Mailbox.CERTIFIED_NAME).syncNewMessages({ false }) { true })
        assertTrue(reaching(Mailbox.CERTIFIED_NAME).inspect().connected)
        assertEquals(FlagUpdateResult.Success, reaching(Mailbox.CERTIFIED_NAME).setSeenFlag(1, true))
        assertEquals(listOf(true), mailbox.read)
    }

    @Test
    fun aServerUnderAnothersCertificateIsRefused() {
        val client = reaching("127.0.0.1")
        val result = client.syncNewMessages({ false }) { true }
        assertTrue("$result", result is SyncResult.Failed && "identity" in result.errorMessage)
        assertFalse(client.inspect().connected)
        assertTrue(client.setSeenFlag(1, true) is FlagUpdateResult.Failed)
        assertTrue(client.deleteMessage(1) is FlagUpdateResult.Failed)
        assertEquals("untouched", listOf(false), mailbox.read)
    }
}

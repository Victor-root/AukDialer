package auk.dialer.vroot.controller.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DescribeTest {
    @Test
    fun nothingThatNamesSomeoneIsLeft() {
        val messages = listOf(
            "Document primary:Recordings/Alice Martin.m4a is not a descendant of primary:Recordings",
            "open failed: Recordings/Alice Martin/2025.m4a",
            "/storage/emulated/0/Recordings/Alice Martin 0612.m4a (No such file)",
            "primary:recordings/for alice and martin.m4a is missing",
            "Permission Denial: reading uri content://com.android.contacts/phone_lookup/0612345678 from Alice",
            "Key \"Alice \"Al\" Martin\" was already used",
            "Not found: Alice Martin",
            "failed to connect to /10.1.2.3 (port 143) from alice@example.org",
            "unknown host imap.alice-martin.example",
            "no line for +33 6 12 34 56 78, 06.12.34.56.78, 0612/345/678",
            "Invalid id=1234567, name=Alice"
        )
        for (message in messages) {
            val told = plainWords(message)
            for (secret in listOf("Alice", "Martin", "alice", "martin", "0612", "612", "10.1.2.3", "345", "1234567", "Recordings")) {
                assertFalse("\"$secret\" is left of \"$message\": $told", secret in told)
            }
        }
    }

    @Test
    fun whatTellsTheCauseStays() {
        assertEquals("No SIM with a supported voicemail protocol", plainWords("No SIM with a supported voicemail protocol"))
        assertEquals("Invalid column phone_account_label", plainWords("Invalid column phone_account_label"))
        assertEquals("requires android.permission.READ_CONTACTS", plainWords("requires android.permission.READ_CONTACTS"))
        assertEquals("Key … was already used", plainWords("Key \"tag:0612345678\" was already used"))
        assertEquals("ServiceState.STATE_EMERGENCY_ONLY, EMERGENCY_ONLY", plainWords("ServiceState.STATE_EMERGENCY_ONLY, EMERGENCY_ONLY"))
    }

    @Test
    fun measuresAreNotNumbers() {
        val line = "speaker at the ear: sensor at 5.000305, far, 123456.7 ms, 1200 of 1997 calls at 12:01:03.221"
        assertEquals("speaker at the ear: sensor at 5.000305, far, 123456.7 ms, 1200 of 1997 calls at 12:01:03.221", masked(line))
        assertEquals("from # to # and #", masked("from +33 6 12 34 56 78 to 0612345678 and 06.12345678"))
    }
}

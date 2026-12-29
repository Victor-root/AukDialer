package auk.dialer.vroot.testing

import android.net.Uri
import android.os.Bundle
import android.provider.BlockedNumberContract
import android.telephony.PhoneNumberUtils
import androidx.core.content.contentValuesOf
import androidx.core.os.bundleOf
import org.robolectric.Robolectric

/** The phone's list of blocked numbers. */
class FakeBlockedNumberProvider : FakeTableProvider(mapOf("blocked" to listOf("original_number", "e164_number"))) {
    var canBlock = true

    fun block(number: String) {
        insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, contentValuesOf("original_number" to number))
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (refused) throw SecurityException("no access")
        @Suppress("DEPRECATION")
        val matching = rows("SELECT _id, original_number FROM blocked").filter { PhoneNumberUtils.compare(it[1], arg) }
        return when (method) {
            "can_current_user_block_numbers" -> bundleOf("can_block" to canBlock)
            "is_blocked" -> bundleOf("blocked" to matching.isNotEmpty(), "block_status" to if (matching.isEmpty()) 0 else 1)
            "unblock" -> {
                matching.forEach { delete(Uri.parse("content://${BlockedNumberContract.AUTHORITY}/blocked/${it[0]}"), null, null) }
                bundleOf("num_deleted" to matching.size)
            }
            else -> error("Unknown call $method")
        }
    }

    companion object {
        fun install(): FakeBlockedNumberProvider =
            Robolectric.buildContentProvider(FakeBlockedNumberProvider::class.java).create(BlockedNumberContract.AUTHORITY).get()
    }
}

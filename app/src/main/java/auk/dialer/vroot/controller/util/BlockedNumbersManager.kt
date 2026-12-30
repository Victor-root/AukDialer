package auk.dialer.vroot.controller.util

import auk.dialer.vroot.controller.journal.Journal
import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract

data class BlockedNumber(
    val id: Long,
    val originalNumber: String,
    val strippedNumber: String?
)

object BlockedNumbersManager {

    fun canBlockNumbers(context: Context): Boolean {
        return try {
            BlockedNumberContract.canCurrentUserBlockNumbers(context)
        } catch (e: Exception) {
            Journal.failed(e) { "blocked numbers" }
            false
        }
    }

    /** The line itself, without the extension dialled once it answers: a call only shows the line. */
    private fun lineOf(number: String) = number.substringBefore(',').substringBefore(';')

    fun isBlocked(context: Context, number: String?): Boolean {
        if (number.isNullOrBlank()) return false
        return try {
            BlockedNumberContract.isBlocked(context, lineOf(number))
        } catch (e: Exception) {
            Journal.failed(e) { "blocked numbers" }
            false
        }
    }

    fun block(context: Context, number: String?): Boolean {
        if (number.isNullOrBlank()) return false
        if (isBlocked(context, number)) return true
        return try {
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, lineOf(number))
            }
            context.contentResolver.insert(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                values
            ).let { added ->
                Journal.note { "blocked numbers: one ${if (added != null) "added" else "REFUSED by the phone"}" }
                added != null
            }
        } catch (e: Exception) {
            Journal.failed(e) { "blocked numbers" }
            false
        }
    }

    fun unblock(context: Context, number: String?): Boolean {
        if (number.isNullOrBlank()) return false
        return try {
            BlockedNumberContract.unblock(context, lineOf(number))
            Journal.note { "blocked numbers: one removed" }
            true
        } catch (e: Exception) {
            Journal.failed(e) { "blocked numbers" }
            false
        }
    }

    fun unblockById(context: Context, id: Long): Boolean {
        return try {
            val uri = android.content.ContentUris.withAppendedId(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                id
            )
            context.contentResolver.delete(uri, null, null) > 0
        } catch (e: Exception) {
            Journal.failed(e) { "blocked numbers" }
            false
        }
    }

    fun getAll(context: Context): List<BlockedNumber> {
        val results = mutableListOf<BlockedNumber>()
        try {
            context.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(
                    BlockedNumberContract.BlockedNumbers.COLUMN_ID,
                    BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER,
                    BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(BlockedNumberContract.BlockedNumbers.COLUMN_ID)
                val originalIndex = cursor.getColumnIndexOrThrow(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER)
                val e164Index = cursor.getColumnIndexOrThrow(BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER)
                while (cursor.moveToNext()) {
                    val original = cursor.getString(originalIndex) ?: continue
                    results.add(
                        BlockedNumber(
                            id = cursor.getLong(idIndex),
                            originalNumber = original,
                            strippedNumber = cursor.getString(e164Index)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Journal.failed(e) { "blocked numbers" }
        }
        return results
    }
}

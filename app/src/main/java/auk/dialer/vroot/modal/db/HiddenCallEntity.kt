package auk.dialer.vroot.modal.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * A call with a hidden contact, taken out of the system call log, where any app allowed to read
 * it would find it, when such calls are to be kept out of the log. It goes back there once its
 * contact is no longer hidden or the calls are shown again.
 */
@Entity(tableName = "hidden_calls")
data class HiddenCallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String,
    val type: Int,
    val date: Long,
    val duration: Long,
    val accountComponent: String? = null,
    val accountId: String? = null
)

@Dao
interface HiddenCallDao {
    @Query("SELECT * FROM hidden_calls ORDER BY date DESC")
    fun getAll(): List<HiddenCallEntity>

    @Insert
    fun insert(calls: List<HiddenCallEntity>)

    @Query("DELETE FROM hidden_calls WHERE id IN (:ids)")
    fun delete(ids: List<Long>)

    @Query("DELETE FROM hidden_calls")
    fun clear()
}

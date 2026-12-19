package auk.dialer.vroot.modal.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/** A short label set on a number that is not a contact, until [expiresAt] (epoch millis) or for good. */
@Entity(tableName = "number_tags")
data class NumberTagEntity(
    @PrimaryKey val number: String,
    val label: String,
    val expiresAt: Long? = null,
    /** The seed of its colour, from [NumberTagColors]; none for the theme's own. */
    val color: Int? = null
)

@Dao
interface NumberTagDao {
    @Query("SELECT * FROM number_tags")
    fun getAll(): List<NumberTagEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(tag: NumberTagEntity)

    @Query("DELETE FROM number_tags WHERE number = :number")
    fun delete(number: String)

    @Query("DELETE FROM number_tags WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    fun deleteExpired(now: Long)
}

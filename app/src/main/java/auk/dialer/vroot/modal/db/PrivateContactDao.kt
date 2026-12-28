package auk.dialer.vroot.modal.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PrivateContactDao {
    @Query("SELECT * FROM private_contacts ORDER BY name ASC")
    fun getAll(): List<PrivateContactEntity>

    @Query("SELECT * FROM private_contacts")
    fun watchAll(): Flow<List<PrivateContactEntity>>

    @Query("SELECT * FROM private_contacts WHERE localId = :id")
    fun getById(id: Long): PrivateContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(contact: PrivateContactEntity): Long

    @Update
    fun update(contact: PrivateContactEntity)

    @Delete
    fun delete(contact: PrivateContactEntity)

    @Query("UPDATE private_contacts SET isHidden = :hidden WHERE localId IN (:ids)")
    fun setHidden(ids: List<Long>, hidden: Boolean)

    @Query("DELETE FROM private_contacts WHERE localId = :id")
    fun deleteById(id: Long)
}

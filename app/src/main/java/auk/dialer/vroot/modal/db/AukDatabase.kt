package auk.dialer.vroot.modal.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [PrivateContactEntity::class, NumberTagEntity::class, HiddenCallEntity::class], version = 7, exportSchema = true)
abstract class AukDatabase : RoomDatabase() {
    abstract fun privateContactDao(): PrivateContactDao
    abstract fun numberTagDao(): NumberTagDao
    abstract fun hiddenCallDao(): HiddenCallDao

    companion object {
        /**
         * One entry per version step, e.g. a Migration(2, 3) when version goes to 3. Room refuses to
         * open the database when a step is missing instead of wiping the private contacts.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(
            // Private contacts gain a company.
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE private_contacts ADD COLUMN company TEXT")
                }
            },
            // Tags on numbers that are not contacts.
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `number_tags` (`number` TEXT NOT NULL, `label` TEXT NOT NULL, `expiresAt` INTEGER, PRIMARY KEY(`number`))")
                }
            },
            // Number tags gain a colour.
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE number_tags ADD COLUMN color INTEGER")
                }
            },
            // Private contacts can be hidden, and the calls with them kept out of the system call log.
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE private_contacts ADD COLUMN isHidden INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `hidden_calls` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `number` TEXT NOT NULL, `type` INTEGER NOT NULL, `date` INTEGER NOT NULL, `duration` INTEGER NOT NULL, `accountComponent` TEXT, `accountId` TEXT)")
                }
            },
            // Private contacts remember the account they came from.
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE private_contacts ADD COLUMN homeAccountName TEXT")
                    db.execSQL("ALTER TABLE private_contacts ADD COLUMN homeAccountType TEXT")
                }
            }
        )
    }
}

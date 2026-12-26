package dev.alsatianconsulting.phoneintegrity.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [SessionEntity::class, EventEntity::class, GpsFixEntity::class, BaselineEntity::class],
    version = 2,
    exportSchema = false
)
abstract class IntegrityDatabase : RoomDatabase() {
    abstract fun dao(): IntegrityDao

    companion object {
        /** 1 -> 2: standalone device baselines. Sessions, events and GPS rows are kept. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `baselines` (`id` TEXT NOT NULL, `takenAtUtc` TEXT NOT NULL, " +
                        "`label` TEXT NOT NULL, `encryptedJson` TEXT NOT NULL, `sha256` TEXT NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }
    }
}

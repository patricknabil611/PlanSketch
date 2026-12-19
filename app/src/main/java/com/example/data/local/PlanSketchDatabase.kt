package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ProjectEntity::class, SyncQueueEntity::class, ProjectVersionEntity::class],
    version = 4,
    exportSchema = false
)
abstract class PlanSketchDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun projectVersionDao(): ProjectVersionDao

    companion object {
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_queue` (
                        `projectId` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `enqueuedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`projectId`)
                    )
                    """.trimIndent()
                )
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_versions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `savedAt` INTEGER NOT NULL,
                        `summary` TEXT NOT NULL,
                        `wallCount` INTEGER NOT NULL,
                        `roomCount` INTEGER NOT NULL,
                        `itemCount` INTEGER NOT NULL,
                        `contentHash` INTEGER NOT NULL,
                        `payloadJson` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_project_versions_projectId_savedAt` ON `project_versions` (`projectId`, `savedAt`)"
                )
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `projects` ADD COLUMN `storageScope` TEXT NOT NULL DEFAULT 'LEGACY'"
                )
                db.execSQL(
                    "ALTER TABLE `projects` ADD COLUMN `accountUid` TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE `projects` ADD COLUMN `lastSyncedRemoteUpdatedAt` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `sync_queue` ADD COLUMN `accountUid` TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        @Volatile
        private var INSTANCE: PlanSketchDatabase? = null

        fun getInstance(context: Context): PlanSketchDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PlanSketchDatabase::class.java,
                    "plansketch_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

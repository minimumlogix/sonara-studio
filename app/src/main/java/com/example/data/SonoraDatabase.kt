package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ProjectEntity::class, TemplateEntity::class, ExportJobEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class SonoraDatabase : RoomDatabase() {
    abstract fun sonoraDao(): SonoraDao

    companion object {
        @Volatile
        private var INSTANCE: SonoraDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `export_jobs` (
                        `id` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `projectName` TEXT NOT NULL,
                        `format` TEXT NOT NULL,
                        `ratioLabel` TEXT NOT NULL,
                        `resolution` TEXT NOT NULL,
                        `fps` INTEGER NOT NULL,
                        `codec` TEXT NOT NULL,
                        `bitrateMbps` INTEGER NOT NULL,
                        `durationSec` INTEGER NOT NULL,
                        `snapshotTimeMs` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `progress` REAL NOT NULL,
                        `statusText` TEXT NOT NULL,
                        `fpsMeasured` REAL NOT NULL,
                        `speedMultiplier` REAL NOT NULL,
                        `etaSeconds` INTEGER NOT NULL,
                        `outputPath` TEXT,
                        `outputUri` TEXT,
                        `errorMessage` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `projectSnapshotJson` TEXT NOT NULL,
                        `configJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        fun getInstance(context: Context): SonoraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SonoraDatabase::class.java,
                    "sonora_studio.db",
                )
                    .addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

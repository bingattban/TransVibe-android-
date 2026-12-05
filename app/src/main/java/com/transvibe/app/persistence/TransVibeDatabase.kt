package com.transvibe.app.persistence

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        JobEntity::class,
        TranscriptSegmentEntity::class,
        TranslationEntity::class,
        CueEditEntity::class,
        BenchmarkRunEntity::class,
        FreezeRecordEntity::class,
        VerifiedSubtitleRangeEntity::class
    ],
    version = 6,
    exportSchema = true
)
abstract class TransVibeDatabase : RoomDatabase() {
    abstract fun jobDao(): JobDao
    abstract fun transcriptDao(): TranscriptDao
    abstract fun benchmarkDao(): BenchmarkDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `freeze_records` (
                        `modelId` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `profileVersion` INTEGER NOT NULL,
                        `approvedByOwner` INTEGER NOT NULL,
                        `ownerSignoffTimestampMs` INTEGER,
                        `notes` TEXT NOT NULL,
                        PRIMARY KEY(`modelId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `translations` ADD COLUMN `sourceLanguage` TEXT NOT NULL DEFAULT 'en'")
                db.execSQL("ALTER TABLE `translations` ADD COLUMN `englishIntermediateText` TEXT")
                db.execSQL("ALTER TABLE `translations` ADD COLUMN `stage1Status` TEXT NOT NULL DEFAULT 'NOT_REQUIRED'")
                db.execSQL("ALTER TABLE `translations` ADD COLUMN `stage2Status` TEXT NOT NULL DEFAULT 'COMPLETED'")
            }
        }

        // Existing translations remain visible; unknown provenance is never reused.
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `translations` ADD COLUMN `inputFingerprint` TEXT")
            }
        }

        // Old jobs have no independently proven live coverage.
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `jobs` ADD COLUMN `liveReadyThroughUs` INTEGER")
            }
        }

        // Independent receipts start empty; never infer them from legacy jobs.
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `verified_subtitle_ranges` (`jobId` TEXT NOT NULL, `startUs` INTEGER NOT NULL, `endUs` INTEGER NOT NULL, `targetLanguage` TEXT NOT NULL, `cueCount` INTEGER NOT NULL, PRIMARY KEY(`jobId`, `startUs`, `endUs`), FOREIGN KEY(`jobId`) REFERENCES `jobs`(`jobId`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            }
        }

        @Volatile
        private var INSTANCE: TransVibeDatabase? = null

        fun getInstance(context: Context): TransVibeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TransVibeDatabase::class.java,
                    "transvibe.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

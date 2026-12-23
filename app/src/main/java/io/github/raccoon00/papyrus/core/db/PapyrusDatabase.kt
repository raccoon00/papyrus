package io.github.raccoon00.papyrus.core.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        PaperEntity::class,
        PaperCopyEntity::class,
        ScannedFileEntity::class,
        DiscoveryLogEntity::class,
        OpenTabEntity::class,
        CopyViewStateEntity::class,
        PaperReferenceEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class PapyrusDatabase : RoomDatabase() {
    abstract fun paperDao(): PaperDao
    abstract fun paperCopyDao(): PaperCopyDao
    abstract fun scannedFileDao(): ScannedFileDao
    abstract fun discoveryLogDao(): DiscoveryLogDao
    abstract fun tabDao(): TabDao
    abstract fun viewStateDao(): ViewStateDao
    abstract fun referenceDao(): ReferenceDao

    companion object {
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE open_tabs ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
                // Reference extraction now supports ACL-style author-year
                // entries; wipe derived rows so they are rebuilt on next open.
                db.execSQL("DELETE FROM paper_references")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reference extraction now preserves hanging-indent entries;
                // wipe derived rows so author-year references are rebuilt.
                db.execSQL("DELETE FROM paper_references")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE paper_references ADD COLUMN citationNumber INTEGER")
                db.execSQL("DELETE FROM paper_references")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // References are derived data; wipe cached rows so improved
                // extraction and identifier parsing run again on next open.
                db.execSQL("DELETE FROM paper_references")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `paper_references` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `paperId` INTEGER NOT NULL,
                        `copyId` INTEGER NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        `rawText` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `rectsJson` TEXT NOT NULL,
                        `doi` TEXT,
                        `arxivId` TEXT,
                        `url` TEXT,
                        `title` TEXT,
                        `year` INTEGER,
                        `matchedPaperId` INTEGER,
                        FOREIGN KEY(`copyId`) REFERENCES `paper_copies`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_paper_references_copyId` ON `paper_references` (`copyId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_paper_references_paperId` ON `paper_references` (`paperId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_paper_references_pageIndex` ON `paper_references` (`pageIndex`)")
            }
        }
    }
}

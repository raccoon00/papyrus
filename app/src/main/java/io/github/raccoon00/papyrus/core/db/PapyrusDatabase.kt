package io.github.raccoon00.papyrus.core.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        PaperEntity::class,
        PaperCopyEntity::class,
        ScannedFileEntity::class,
        DiscoveryLogEntity::class,
        OpenTabEntity::class,
        CopyViewStateEntity::class,
    ],
    version = 2,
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
}

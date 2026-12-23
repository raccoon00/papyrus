package io.github.raccoon00.papyrus.core.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.raccoon00.papyrus.core.db.DiscoveryLogDao
import io.github.raccoon00.papyrus.core.db.PapyrusDatabase
import io.github.raccoon00.papyrus.core.db.PaperCopyDao
import io.github.raccoon00.papyrus.core.db.PaperDao
import io.github.raccoon00.papyrus.core.db.ReferenceDao
import io.github.raccoon00.papyrus.core.db.ScannedFileDao
import io.github.raccoon00.papyrus.core.db.TabDao
import io.github.raccoon00.papyrus.core.db.ViewStateDao
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PapyrusDatabase =
        Room.databaseBuilder(context, PapyrusDatabase::class.java, "papyrus.db")
            .addMigrations(
            PapyrusDatabase.MIGRATION_2_3,
            PapyrusDatabase.MIGRATION_3_4,
            PapyrusDatabase.MIGRATION_4_5,
            PapyrusDatabase.MIGRATION_5_6,
            PapyrusDatabase.MIGRATION_6_7,
        )
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun providePaperDao(db: PapyrusDatabase): PaperDao = db.paperDao()
    @Provides fun providePaperCopyDao(db: PapyrusDatabase): PaperCopyDao = db.paperCopyDao()
    @Provides fun provideScannedFileDao(db: PapyrusDatabase): ScannedFileDao = db.scannedFileDao()
    @Provides fun provideDiscoveryLogDao(db: PapyrusDatabase): DiscoveryLogDao = db.discoveryLogDao()
    @Provides fun provideTabDao(db: PapyrusDatabase): TabDao = db.tabDao()
    @Provides fun provideViewStateDao(db: PapyrusDatabase): ViewStateDao = db.viewStateDao()
    @Provides fun provideReferenceDao(db: PapyrusDatabase): ReferenceDao = db.referenceDao()

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun provideOkHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()
}

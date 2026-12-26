package com.inktone.infrastructure.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.inktone.infrastructure.database.Fts4TablePurger
import androidx.sqlite.db.SupportSQLiteDatabase
import com.inktone.infrastructure.database.InkToneDatabase
import com.inktone.infrastructure.database.MIGRATION_1_2
import com.inktone.infrastructure.database.MIGRATION_2_3
import com.inktone.infrastructure.database.MIGRATION_3_4
import com.inktone.infrastructure.database.MIGRATION_4_5
import com.inktone.infrastructure.database.MIGRATION_5_6
import com.inktone.infrastructure.database.MIGRATION_6_7
import com.inktone.infrastructure.database.MIGRATION_7_8
import com.inktone.infrastructure.database.MIGRATION_8_9
import com.inktone.infrastructure.database.MIGRATION_9_10
import com.inktone.infrastructure.database.MIGRATION_10_11
import com.inktone.infrastructure.database.MIGRATION_11_12
import com.inktone.infrastructure.database.MIGRATION_12_13
import com.inktone.infrastructure.database.MIGRATION_13_14
import com.inktone.infrastructure.database.MIGRATION_14_15
import com.inktone.infrastructure.database.MIGRATION_15_16
import com.inktone.infrastructure.database.MIGRATION_16_17
import com.inktone.infrastructure.database.MIGRATION_17_18
import com.inktone.infrastructure.database.MIGRATION_18_19
import com.inktone.infrastructure.database.MIGRATION_19_20
import com.inktone.infrastructure.database.MIGRATION_20_21
import com.inktone.infrastructure.database.MIGRATION_21_22
import com.inktone.infrastructure.database.MIGRATION_22_23
import com.inktone.infrastructure.database.MIGRATION_23_24
import com.inktone.infrastructure.database.MIGRATION_24_25
import com.inktone.infrastructure.database.MIGRATION_25_26
import com.inktone.infrastructure.database.MIGRATION_26_27
import com.inktone.infrastructure.database.MIGRATION_27_28
import com.inktone.infrastructure.database.MIGRATION_28_29
import com.inktone.infrastructure.database.MIGRATION_29_30
import com.inktone.infrastructure.database.MIGRATION_30_31
import com.inktone.infrastructure.database.MIGRATION_31_32
import com.inktone.infrastructure.database.MIGRATION_32_33
import com.inktone.infrastructure.database.MIGRATION_33_34
import com.inktone.infrastructure.database.MIGRATION_34_35
import com.inktone.infrastructure.database.MIGRATION_35_36
import com.inktone.infrastructure.database.MIGRATION_36_37
import com.inktone.infrastructure.database.MIGRATION_37_38
import com.inktone.infrastructure.database.MIGRATION_38_39
import com.inktone.infrastructure.database.MIGRATION_39_40
import com.inktone.infrastructure.database.MIGRATION_40_41
import com.inktone.infrastructure.database.MIGRATION_41_42
import com.inktone.infrastructure.database.MIGRATION_42_43
import com.inktone.infrastructure.database.MIGRATION_43_44
import com.inktone.infrastructure.database.MIGRATION_44_45
import com.inktone.infrastructure.database.MIGRATION_45_46
import com.inktone.infrastructure.database.MIGRATION_46_47
import com.inktone.infrastructure.database.MIGRATION_47_48
import com.inktone.infrastructure.database.MIGRATION_48_49
import com.inktone.infrastructure.database.MIGRATION_49_50
import com.inktone.infrastructure.database.MIGRATION_50_51
import com.inktone.infrastructure.database.MIGRATION_51_52
import com.inktone.infrastructure.database.MIGRATION_52_53
import com.inktone.infrastructure.database.MIGRATION_53_54
import com.inktone.infrastructure.database.MIGRATION_54_55
import com.inktone.infrastructure.database.MIGRATION_55_56
import com.inktone.infrastructure.database.MIGRATION_56_57
import com.inktone.infrastructure.database.MIGRATION_57_58
import com.inktone.infrastructure.database.MIGRATION_58_59
import com.inktone.infrastructure.database.MIGRATION_59_60
import com.inktone.infrastructure.database.MIGRATION_60_61
import com.inktone.infrastructure.database.MIGRATION_61_62
import com.inktone.infrastructure.database.MIGRATION_62_63
import com.inktone.infrastructure.database.MIGRATION_63_64
import com.inktone.infrastructure.database.MIGRATION_64_65
import com.inktone.infrastructure.database.MIGRATION_65_66
import com.inktone.infrastructure.database.MIGRATION_66_67
import com.inktone.infrastructure.database.MIGRATION_67_68
import com.inktone.infrastructure.database.MIGRATION_68_69
import com.inktone.infrastructure.database.MIGRATION_69_70
import com.inktone.infrastructure.database.MIGRATION_70_71
import com.inktone.infrastructure.database.MIGRATION_71_72
import com.inktone.infrastructure.database.MIGRATION_72_73
import com.inktone.infrastructure.database.MIGRATION_73_74
import com.inktone.infrastructure.database.MIGRATION_74_75
import com.inktone.infrastructure.database.MIGRATION_75_76
import com.inktone.infrastructure.database.MIGRATION_76_77
import com.inktone.infrastructure.database.MIGRATION_77_78
import com.inktone.infrastructure.database.MIGRATION_78_79
import com.inktone.infrastructure.database.MIGRATION_79_80
import com.inktone.infrastructure.database.SearchIndexRebuilder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): InkToneDatabase =
        Room.databaseBuilder(context, InkToneDatabase::class.java, "inktone.db")
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING) // K1 — Blueprint §6.5, ADR-016
            // PAS de fallbackToDestructiveMigration ici (K4) : toute migration
            // manquante doit faire planter l'app, jamais effacer les données.
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37, MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43, MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49, MIGRATION_49_50, MIGRATION_50_51, MIGRATION_51_52, MIGRATION_52_53, MIGRATION_53_54, MIGRATION_54_55, MIGRATION_55_56, MIGRATION_56_57, MIGRATION_57_58, MIGRATION_58_59, MIGRATION_59_60, MIGRATION_60_61, MIGRATION_61_62, MIGRATION_62_63, MIGRATION_63_64, MIGRATION_64_65, MIGRATION_65_66, MIGRATION_66_67, MIGRATION_67_68, MIGRATION_68_69, MIGRATION_69_70, MIGRATION_70_71, MIGRATION_71_72, MIGRATION_72_73, MIGRATION_73_74, MIGRATION_74_75, MIGRATION_75_76, MIGRATION_76_77, MIGRATION_77_78, MIGRATION_78_79, MIGRATION_79_80)
            // Ancien index plein texte : vidé par lots en arrière-plan (audit UX D8), jamais d'un bloc.
            .addCallback(object : RoomDatabase.Callback() {
                // Une installation neuve crée l'index sans migration : même réglage qu'en MIGRATION_43_44.
                override fun onCreate(db: SupportSQLiteDatabase) {
                    SearchIndexRebuilder.enableAutomerge(db)
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    Thread({ runCatching { Fts4TablePurger.purge(db, "sentence_fts") } }, "legacy-search-index-purge").apply {
                        priority = Thread.MIN_PRIORITY
                    }.start()
                }
            })
            .build()

    @Provides fun providePublicationDao(db: InkToneDatabase) = db.publicationDao()
    @Provides fun providePublicationTagsDao(db: InkToneDatabase) = db.publicationTagsDao()
    @Provides fun provideReadingStateDao(db: InkToneDatabase) = db.readingStateDao()
    @Provides fun provideReadingSessionDao(db: InkToneDatabase) = db.readingSessionDao()
    @Provides fun provideBookmarkDao(db: InkToneDatabase) = db.bookmarkDao()
    @Provides fun provideVocabularyDao(db: InkToneDatabase) = db.vocabularyDao()
    @Provides fun provideAnnotationDao(db: InkToneDatabase) = db.annotationDao()
    @Provides fun provideVoiceProfileDao(db: InkToneDatabase) = db.voiceProfileDao()
    @Provides fun provideUserPreferencesDao(db: InkToneDatabase) = db.userPreferencesDao()
    @Provides fun provideSentenceFtsDao(db: InkToneDatabase) = db.sentenceFtsDao()
    @Provides fun providePronunciationRuleDao(db: InkToneDatabase) = db.pronunciationRuleDao()
    @Provides fun provideLibraryItemDao(db: InkToneDatabase) = db.libraryItemDao()
    @Provides fun provideImportResultDao(db: InkToneDatabase) = db.importResultDao()
    @Provides fun provideCustomThemeDao(db: InkToneDatabase) = db.customThemeDao()
    @Provides fun providePendingConflictDao(db: InkToneDatabase) = db.pendingConflictDao()
    @Provides fun provideCatalogDao(db: InkToneDatabase) = db.catalogDao()
    @Provides fun provideSyncTombstoneDao(db: InkToneDatabase) = db.syncTombstoneDao()
    @Provides fun provideFreeNoteDao(db: InkToneDatabase) = db.freeNoteDao()
    @Provides fun provideWatchedFolderDao(db: InkToneDatabase) = db.watchedFolderDao()
}

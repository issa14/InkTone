package com.inktone.infrastructure.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.inktone.infrastructure.database.converter.StringListConverter
import com.inktone.infrastructure.database.dao.AnnotationDao
import com.inktone.infrastructure.database.dao.SyncTombstoneDao
import com.inktone.infrastructure.database.entity.SyncTombstoneEntity
import com.inktone.infrastructure.database.dao.BookmarkDao
import com.inktone.infrastructure.database.dao.VocabularyDao
import com.inktone.infrastructure.database.dao.CatalogDao
import com.inktone.infrastructure.database.dao.CustomThemeDao
import com.inktone.infrastructure.database.dao.FreeNoteDao
import com.inktone.infrastructure.database.dao.WatchedFolderDao
import com.inktone.infrastructure.database.dao.ImportResultDao
import com.inktone.infrastructure.database.dao.LibraryItemDao
import com.inktone.infrastructure.database.dao.PendingConflictDao
import com.inktone.infrastructure.database.dao.PronunciationRuleDao
import com.inktone.infrastructure.database.dao.PublicationDao
import com.inktone.infrastructure.database.dao.PublicationTagsDao
import com.inktone.infrastructure.database.dao.ReadingSessionDao
import com.inktone.infrastructure.database.dao.ReadingStateDao
import com.inktone.infrastructure.database.dao.SentenceFtsDao
import com.inktone.infrastructure.database.dao.UserPreferencesDao
import com.inktone.infrastructure.database.dao.VoiceProfileDao
import com.inktone.infrastructure.database.entity.AnnotationEntity
import com.inktone.infrastructure.database.entity.BookmarkEntity
import com.inktone.infrastructure.database.entity.CatalogEntity
import com.inktone.infrastructure.database.entity.CustomThemeEntity
import com.inktone.infrastructure.database.entity.FreeNoteEntity
import com.inktone.infrastructure.database.entity.ImportResultEntity
import com.inktone.infrastructure.database.entity.LibraryItemView
import com.inktone.infrastructure.database.entity.PendingConflictEntity
import com.inktone.infrastructure.database.entity.PronunciationRuleEntity
import com.inktone.infrastructure.database.entity.PublicationEntity
import com.inktone.infrastructure.database.entity.ReadingSessionEntity
import com.inktone.infrastructure.database.entity.ReadingStateEntity
import com.inktone.infrastructure.database.entity.SentenceFtsEntity
import com.inktone.infrastructure.database.entity.SentenceIndexRangeEntity
import com.inktone.infrastructure.database.entity.UserPreferencesEntity
import com.inktone.infrastructure.database.entity.VoiceProfileEntity
import com.inktone.infrastructure.database.entity.WatchedFolderDocumentEntity
import com.inktone.infrastructure.database.entity.WatchedFolderEntity
import com.inktone.infrastructure.database.entity.VocabularyWordEntity

@Database(
    entities = [
        PublicationEntity::class, ReadingStateEntity::class, ReadingSessionEntity::class,
        BookmarkEntity::class, AnnotationEntity::class, VoiceProfileEntity::class,
        UserPreferencesEntity::class, SentenceFtsEntity::class, PronunciationRuleEntity::class,
        ImportResultEntity::class, CustomThemeEntity::class, PendingConflictEntity::class,
        CatalogEntity::class, SyncTombstoneEntity::class, SentenceIndexRangeEntity::class,
        FreeNoteEntity::class, WatchedFolderEntity::class, WatchedFolderDocumentEntity::class,
        VocabularyWordEntity::class,
    ],
    views = [LibraryItemView::class],
    version = 80, // Révision du vocabulaire (MIGRATION_79_80)
    exportSchema = true, // condition du harnais de migration — Tâche 2.4
)
@TypeConverters(StringListConverter::class)
abstract class InkToneDatabase : RoomDatabase() {
    abstract fun publicationDao(): PublicationDao
    abstract fun publicationTagsDao(): PublicationTagsDao
    abstract fun readingStateDao(): ReadingStateDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun vocabularyDao(): VocabularyDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun voiceProfileDao(): VoiceProfileDao
    abstract fun userPreferencesDao(): UserPreferencesDao
    abstract fun sentenceFtsDao(): SentenceFtsDao
    abstract fun pronunciationRuleDao(): PronunciationRuleDao
    abstract fun libraryItemDao(): LibraryItemDao
    abstract fun importResultDao(): ImportResultDao
    abstract fun customThemeDao(): CustomThemeDao
    abstract fun pendingConflictDao(): PendingConflictDao
    abstract fun catalogDao(): CatalogDao
    abstract fun syncTombstoneDao(): SyncTombstoneDao
    abstract fun freeNoteDao(): FreeNoteDao
    abstract fun watchedFolderDao(): WatchedFolderDao
}

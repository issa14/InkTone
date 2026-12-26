package com.inktone.data.di

import com.inktone.domain.usecase.ApplyOnlineMetadataUseCase
import com.inktone.domain.usecase.FindOnlineMetadataUseCase
import com.inktone.domain.service.RemoteImageDownloader
import com.inktone.domain.service.OnlineMetadataSource
import com.inktone.domain.service.OnlineDictionaryCatalog
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.usecase.InstallOnlineDictionaryUseCase
import com.inktone.domain.usecase.StopWatchingFolderUseCase
import com.inktone.domain.usecase.WatchFolderUseCase
import com.inktone.domain.usecase.ScanWatchedFolderUseCase
import com.inktone.domain.service.WatchedFolderScheduler
import com.inktone.domain.service.ImportScheduler
import com.inktone.domain.service.FolderScanner
import com.inktone.domain.repository.WatchedFolderRepository
import com.inktone.domain.usecase.ExportAnnotationsUseCase
import com.inktone.domain.service.ChosenCoverStore
import com.inktone.domain.service.CoverImageInspector
import com.inktone.domain.service.VoiceModelDownloadScheduler
import com.inktone.domain.service.VoiceModelDownloadService
import com.inktone.domain.usecase.NaturalVoiceOfferUseCase
import android.content.Context
import com.inktone.data.export.ExportStatisticsUseCase
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.BookmarkRepository
import com.inktone.domain.repository.FreeNoteRepository
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.repository.ConflictQueueRepository
import com.inktone.domain.repository.OpdsCatalogRepository
import com.inktone.domain.repository.SyncAccountRepository
import com.inktone.domain.service.AudioPlayer
import com.inktone.domain.service.SyncNowService
import com.inktone.domain.repository.ThemeRepository
import com.inktone.domain.repository.VoiceProfileRepository
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.ImportSessionStore
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.PreAnalysisBuilder
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.PreAnalysisStore
import com.inktone.domain.service.SearchService
import com.inktone.domain.service.SyncOperationTracker
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.service.TtsSegmentCache
import com.inktone.domain.service.OpdsCredentialsStore
import com.inktone.domain.service.OpdsDownloadScheduler
import com.inktone.domain.service.OpdsFeedParser
import com.inktone.domain.service.OpdsHttpClient
import com.inktone.domain.service.StatisticsExportService
import com.inktone.domain.usecase.GetAnnotationPassageUseCase
import com.inktone.domain.usecase.AddAnnotationUseCase
import com.inktone.domain.usecase.ApplyAccessibilityPresetUseCase
import com.inktone.domain.usecase.ChangePublicationLanguageUseCase
import com.inktone.domain.usecase.SetPublicationReadingStatusUseCase
import com.inktone.domain.usecase.CreateBookmarkUseCase
import com.inktone.domain.usecase.DeleteAnnotationUseCase
import com.inktone.domain.usecase.DeleteBookmarkUseCase
import com.inktone.domain.usecase.DeleteFreeNoteUseCase
import com.inktone.domain.usecase.DeleteCustomThemeUseCase
import com.inktone.domain.usecase.DeleteLibraryItemUseCase
import com.inktone.domain.usecase.ExportLibraryUseCase
import com.inktone.domain.usecase.GetCurrentBookUseCase
import com.inktone.domain.usecase.GetFreeNoteUseCase
import com.inktone.domain.usecase.ObserveResumePublicationUseCase
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.ObserveLibraryCountsUseCase
import com.inktone.domain.usecase.GetPeriodStatisticsUseCase
import com.inktone.domain.usecase.GetReadingJournalUseCase
import com.inktone.domain.usecase.GetCatalogsUseCase
import com.inktone.domain.usecase.AddCatalogUseCase
import com.inktone.domain.usecase.BrowseOpdsFeedUseCase
import com.inktone.domain.usecase.DetectCatalogUseCase
import com.inktone.domain.service.CatalogProbe
import com.inktone.domain.usecase.DownloadOpdsBookUseCase
import com.inktone.domain.usecase.DownloadWebBookUseCase
import com.inktone.domain.usecase.ReadTextAloudUseCase
import com.inktone.domain.usecase.RemoveCatalogUseCase
import com.inktone.domain.usecase.SearchOpdsFeedUseCase
import com.inktone.domain.usecase.UpdateCatalogUseCase
import com.inktone.domain.usecase.GetVoiceProfilesUseCase
import com.inktone.domain.usecase.ImportPublicationUseCase
import com.inktone.domain.usecase.ObserveSyncUiStateUseCase
import com.inktone.domain.usecase.RefreshTextDerivedDataUseCase
import com.inktone.domain.usecase.BackfillChapterHeadingsUseCase
import com.inktone.domain.usecase.RecomputeSeriesUseCase
import com.inktone.domain.usecase.OverridePublicationSeriesUseCase
import com.inktone.domain.usecase.BackfillCoverAspectRatiosUseCase
import com.inktone.domain.usecase.BackfillFinishedDatesUseCase
import com.inktone.domain.usecase.BackfillChapterLengthsUseCase
import com.inktone.domain.usecase.CopyLibraryToPrivateStorageUseCase
import com.inktone.domain.usecase.RegenerateCoversUseCase
import com.inktone.domain.usecase.ResolvePositionConflictUseCase
import com.inktone.domain.usecase.SaveFreeNoteUseCase
import com.inktone.domain.usecase.SynchronizeNowUseCase
import com.inktone.domain.usecase.SearchPublicationUseCase
import com.inktone.domain.usecase.DeletePublicationUseCase
import com.inktone.domain.usecase.ChooseCoverUseCase
import com.inktone.domain.usecase.ChooseGenresUseCase
import com.inktone.domain.usecase.DeleteTagUseCase
import com.inktone.domain.usecase.RenameTagUseCase
import com.inktone.domain.usecase.TagPublicationsUseCase
import com.inktone.domain.usecase.ToggleFavoriteUseCase
import com.inktone.domain.usecase.ToggleLibraryItemPinUseCase
import com.inktone.domain.usecase.TogglePinUseCase
import com.inktone.domain.usecase.UpdatePublicationMetadataUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import com.inktone.domain.usecase.UpdateAnnotationUseCase
import com.inktone.domain.usecase.UpdateBookmarkNoteUseCase
import com.inktone.infrastructure.database.dao.PublicationDao
import com.inktone.infrastructure.database.dao.ReadingSessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton
import com.inktone.domain.usecase.PreAnalyzePublicationUseCase
import com.inktone.domain.usecase.PublicationLocatorReanchorer
import kotlinx.coroutines.Dispatchers

/**
 * Fournit les Use Cases du domaine a constructeur simple (Tache 1.8 :
 * pas de @Inject dans domain/, qui reste pur Kotlin sans annotation de
 * framework de DI). Ajoutes au fil des phases qui les consomment
 * reellement (Tache 3.5 : UpdateReadingStateUseCase ; Tache 3.7 :
 * GetReadingStateUseCase pour verifier la reprise K3 ; Tache 5.5 :
 * GetVoiceProfilesUseCase pour le selecteur de voix de PlayerScreen ;
 * Tache 6.2 : ImportPublicationUseCase, consomme par ImportWorker ;
 * Tache 6.7 : ExportLibraryUseCase ; Tache 6.6 : ToggleFavoriteUseCase,
 * consomme par LibraryViewModel ; Tache 7.1 : AddAnnotationUseCase ;
 * Tache 7.2 : CreateBookmarkUseCase/DeleteBookmarkUseCase, consommes par
 * ReaderViewModel),
 * pas par anticipation.
 */
@Module
@InstallIn(SingletonComponent::class)
object UseCaseModule {
    @Provides
    @Singleton
    fun provideImportSessionStore(): ImportSessionStore = ImportSessionStore()

    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemDefaultZone()

    @Provides
    fun provideReadTextAloudUseCase(
        ttsEngine: TtsEngine,
        audioPlayer: AudioPlayer,
        playbackSession: PlaybackSession,
        voiceProfileRepository: VoiceProfileRepository,
        preferencesRepository: PreferencesRepository,
    ): ReadTextAloudUseCase = ReadTextAloudUseCase(
        ttsEngine, audioPlayer, playbackSession, voiceProfileRepository, preferencesRepository,
        synthesisDispatcher = Dispatchers.Default,
    )

    @Provides
    fun provideUpdateReadingStateUseCase(
        readingStateRepository: ReadingStateRepository,
    ): UpdateReadingStateUseCase = UpdateReadingStateUseCase(readingStateRepository)

    @Provides
    fun provideGetReadingStateUseCase(
        readingStateRepository: ReadingStateRepository,
    ): GetReadingStateUseCase = GetReadingStateUseCase(readingStateRepository)

    @Provides
    fun provideNaturalVoiceOfferUseCase(
        preferencesRepository: PreferencesRepository,
        voiceProfileRepository: VoiceProfileRepository,
        voiceModelDownloadService: VoiceModelDownloadService,
        voiceModelDownloadScheduler: VoiceModelDownloadScheduler,
    ): NaturalVoiceOfferUseCase = NaturalVoiceOfferUseCase(
        preferencesRepository, voiceProfileRepository, voiceModelDownloadService, voiceModelDownloadScheduler,
    )

    @Provides
    fun provideGetVoiceProfilesUseCase(
        voiceProfileRepository: VoiceProfileRepository,
    ): GetVoiceProfilesUseCase = GetVoiceProfilesUseCase(voiceProfileRepository)

    @Provides
    fun provideObserveSyncUiStateUseCase(
        syncAccountRepository: SyncAccountRepository,
        syncOperationTracker: SyncOperationTracker,
    ): ObserveSyncUiStateUseCase = ObserveSyncUiStateUseCase(syncAccountRepository, syncOperationTracker)

    @Provides
    fun provideSynchronizeNowUseCase(
        syncNowService: SyncNowService,
    ): SynchronizeNowUseCase = SynchronizeNowUseCase(syncNowService)

    @Provides
    fun provideResolvePositionConflictUseCase(
        readingStateRepository: ReadingStateRepository,
        conflictQueueRepository: ConflictQueueRepository,
    ): ResolvePositionConflictUseCase = ResolvePositionConflictUseCase(readingStateRepository, conflictQueueRepository)

    @Provides
    fun provideInstallOnlineDictionaryUseCase(
        catalog: OnlineDictionaryCatalog,
        repository: DictionaryRepository,
    ): InstallOnlineDictionaryUseCase = InstallOnlineDictionaryUseCase(catalog, repository)

    @Provides
    fun provideFindOnlineMetadataUseCase(
        publicationRepository: PublicationRepository,
        preferencesRepository: PreferencesRepository,
        source: OnlineMetadataSource,
    ): FindOnlineMetadataUseCase = FindOnlineMetadataUseCase(publicationRepository, preferencesRepository, source)

    @Provides
    fun provideApplyOnlineMetadataUseCase(
        publicationRepository: PublicationRepository,
        imageDownloader: RemoteImageDownloader,
        chooseCover: ChooseCoverUseCase,
    ): ApplyOnlineMetadataUseCase = ApplyOnlineMetadataUseCase(publicationRepository, imageDownloader, chooseCover)

    @Provides
    @Singleton
    fun provideScanWatchedFolderUseCase(
        repository: WatchedFolderRepository,
        scanner: FolderScanner,
        importScheduler: ImportScheduler,
    ): ScanWatchedFolderUseCase = ScanWatchedFolderUseCase(repository, scanner, importScheduler)

    @Provides
    fun provideWatchFolderUseCase(
        repository: WatchedFolderRepository,
        scanner: FolderScanner,
        scheduler: WatchedFolderScheduler,
    ): WatchFolderUseCase = WatchFolderUseCase(repository, scanner, scheduler)

    @Provides
    fun provideStopWatchingFolderUseCase(
        repository: WatchedFolderRepository,
        scanner: FolderScanner,
        scheduler: WatchedFolderScheduler,
    ): StopWatchingFolderUseCase = StopWatchingFolderUseCase(repository, scanner, scheduler)

    @Provides
    fun provideImportPublicationUseCase(
        publicationParser: PublicationParser,
        publicationRepository: PublicationRepository,
        fileStorageService: FileStorageService,
        searchService: SearchService,
        chapterParser: ChapterParser,
        documentConverter: com.inktone.domain.service.DocumentConverter,
    ): ImportPublicationUseCase = ImportPublicationUseCase(
        publicationParser, publicationRepository, fileStorageService, searchService, chapterParser,
        currentParserVersion = com.inktone.data.preanalysis.FilePreAnalysisStore.PARSER_VERSION,
        documentConverter = documentConverter,
    )

    @Provides
    fun provideRefreshTextDerivedDataUseCase(
        publicationRepository: PublicationRepository,
        publicationParser: PublicationParser,
        preAnalysisBuilder: PreAnalysisBuilder,
        preAnalysisStore: PreAnalysisStore,
        searchService: SearchService,
        readingStateRepository: ReadingStateRepository,
        bookmarkRepository: BookmarkRepository,
        annotationRepository: AnnotationRepository,
    ): RefreshTextDerivedDataUseCase =
        RefreshTextDerivedDataUseCase(
            publicationRepository, publicationParser, preAnalysisBuilder, preAnalysisStore, searchService,
            PublicationLocatorReanchorer(readingStateRepository, bookmarkRepository, annotationRepository),
            currentParserVersion = com.inktone.data.preanalysis.FilePreAnalysisStore.PARSER_VERSION,
        )

    @Provides
    fun providePreAnalyzePublicationUseCase(
        publicationRepository: PublicationRepository,
        publicationParser: PublicationParser,
        preAnalysisBuilder: PreAnalysisBuilder,
        preAnalysisStore: PreAnalysisStore,
    ): PreAnalyzePublicationUseCase =
        PreAnalyzePublicationUseCase(publicationRepository, publicationParser, preAnalysisBuilder, preAnalysisStore)

    @Provides
    fun provideCopyLibraryToPrivateStorageUseCase(
        publicationRepository: PublicationRepository,
        fileStorageService: FileStorageService,
    ): CopyLibraryToPrivateStorageUseCase = CopyLibraryToPrivateStorageUseCase(publicationRepository, fileStorageService)

    @Provides
    fun provideBackfillChapterLengthsUseCase(
        publicationRepository: PublicationRepository,
        publicationParser: PublicationParser,
    ): BackfillChapterLengthsUseCase =
        BackfillChapterLengthsUseCase(publicationRepository, publicationParser)

    @Provides
    fun provideBackfillChapterHeadingsUseCase(
        publicationRepository: PublicationRepository,
        publicationParser: PublicationParser,
        preAnalysisBuilder: PreAnalysisBuilder,
    ): BackfillChapterHeadingsUseCase =
        BackfillChapterHeadingsUseCase(publicationRepository, publicationParser, preAnalysisBuilder)

    @Provides
    fun provideExportLibraryUseCase(
        publicationRepository: PublicationRepository,
        fileStorageService: FileStorageService,
    ): ExportLibraryUseCase = ExportLibraryUseCase(publicationRepository, fileStorageService)

    @Provides
    fun provideToggleFavoriteUseCase(
        publicationRepository: PublicationRepository,
    ): ToggleFavoriteUseCase = ToggleFavoriteUseCase(publicationRepository)

    @Provides
    fun provideTagPublicationsUseCase(
        publicationRepository: PublicationRepository,
    ): TagPublicationsUseCase = TagPublicationsUseCase(publicationRepository)

    @Provides
    fun provideChooseCoverUseCase(
        publicationRepository: PublicationRepository,
        chosenCoverStore: ChosenCoverStore,
        publicationParser: PublicationParser,
        fileStorageService: FileStorageService,
    ): ChooseCoverUseCase = ChooseCoverUseCase(publicationRepository, chosenCoverStore, publicationParser, fileStorageService)

    @Provides
    fun provideChooseGenresUseCase(
        publicationRepository: PublicationRepository,
    ): ChooseGenresUseCase = ChooseGenresUseCase(publicationRepository)

    @Provides
    fun provideRenameTagUseCase(
        publicationRepository: PublicationRepository,
    ): RenameTagUseCase = RenameTagUseCase(publicationRepository)

    @Provides
    fun provideDeleteTagUseCase(
        publicationRepository: PublicationRepository,
    ): DeleteTagUseCase = DeleteTagUseCase(publicationRepository)

    @Provides
    fun provideExportAnnotationsUseCase(
        annotationRepository: AnnotationRepository,
        publicationRepository: PublicationRepository,
        chapterParser: ChapterParser,
    ): ExportAnnotationsUseCase = ExportAnnotationsUseCase(annotationRepository, publicationRepository, chapterParser)

    @Provides
    fun provideGetAnnotationPassageUseCase(
        publicationRepository: PublicationRepository,
        chapterParser: ChapterParser,
    ): GetAnnotationPassageUseCase = GetAnnotationPassageUseCase(publicationRepository, chapterParser)

    @Provides
    fun provideTogglePinUseCase(
        publicationRepository: PublicationRepository,
    ): TogglePinUseCase = TogglePinUseCase(publicationRepository)

    @Provides
    fun provideRecomputeSeriesUseCase(
        publicationRepository: PublicationRepository,
    ): RecomputeSeriesUseCase = RecomputeSeriesUseCase(publicationRepository)

    @Provides
    fun provideOverridePublicationSeriesUseCase(
        publicationRepository: PublicationRepository,
    ): OverridePublicationSeriesUseCase = OverridePublicationSeriesUseCase(publicationRepository)

    @Provides
    fun provideUpdatePublicationMetadataUseCase(
        publicationRepository: PublicationRepository,
    ): UpdatePublicationMetadataUseCase = UpdatePublicationMetadataUseCase(publicationRepository)

    @Provides
    fun provideChangePublicationLanguageUseCase(
        publicationRepository: PublicationRepository,
        preAnalysisStore: PreAnalysisStore,
        chapterParser: ChapterParser,
    ): ChangePublicationLanguageUseCase =
        ChangePublicationLanguageUseCase(publicationRepository, preAnalysisStore, chapterParser)

    @Provides
    fun provideSetPublicationReadingStatusUseCase(
        publicationRepository: PublicationRepository,
        readingStateRepository: ReadingStateRepository,
    ): SetPublicationReadingStatusUseCase =
        SetPublicationReadingStatusUseCase(publicationRepository, readingStateRepository)

    @Provides
    fun provideDeletePublicationUseCase(
        publicationRepository: PublicationRepository,
        preAnalysisStore: PreAnalysisStore,
        ttsSegmentCache: TtsSegmentCache,
        playbackSession: PlaybackSession,
        searchService: SearchService,
        fileStorageService: FileStorageService,
        seriesRecomputeScheduler: com.inktone.domain.service.SeriesRecomputeScheduler,
    ): DeletePublicationUseCase = DeletePublicationUseCase(
        publicationRepository, preAnalysisStore, ttsSegmentCache, playbackSession, searchService,
        fileStorageService, seriesRecomputeScheduler,
    )

    @Provides
    fun provideRegenerateCoversUseCase(
        publicationRepository: PublicationRepository,
        publicationParser: PublicationParser,
    ): RegenerateCoversUseCase = RegenerateCoversUseCase(publicationRepository, publicationParser)

    @Provides
    fun provideAddAnnotationUseCase(
        annotationRepository: AnnotationRepository,
    ): AddAnnotationUseCase = AddAnnotationUseCase(annotationRepository)

    @Provides
    fun provideCreateBookmarkUseCase(
        bookmarkRepository: BookmarkRepository,
    ): CreateBookmarkUseCase = CreateBookmarkUseCase(bookmarkRepository)

    @Provides
    fun provideDeleteBookmarkUseCase(
        bookmarkRepository: BookmarkRepository,
    ): DeleteBookmarkUseCase = DeleteBookmarkUseCase(bookmarkRepository)

    @Provides
    fun provideUpdateBookmarkNoteUseCase(
        bookmarkRepository: BookmarkRepository,
    ): UpdateBookmarkNoteUseCase = UpdateBookmarkNoteUseCase(bookmarkRepository)

    @Provides
    fun provideDeleteAnnotationUseCase(
        annotationRepository: AnnotationRepository,
    ): DeleteAnnotationUseCase = DeleteAnnotationUseCase(annotationRepository)

    @Provides
    fun provideUpdateAnnotationUseCase(
        annotationRepository: AnnotationRepository,
    ): UpdateAnnotationUseCase = UpdateAnnotationUseCase(annotationRepository)

    @Provides
    fun provideToggleLibraryItemPinUseCase(
        annotationRepository: AnnotationRepository,
        bookmarkRepository: BookmarkRepository,
        freeNoteRepository: FreeNoteRepository,
    ): ToggleLibraryItemPinUseCase = ToggleLibraryItemPinUseCase(annotationRepository, bookmarkRepository, freeNoteRepository)

    @Provides
    fun provideDeleteLibraryItemUseCase(
        annotationRepository: AnnotationRepository,
        bookmarkRepository: BookmarkRepository,
        freeNoteRepository: FreeNoteRepository,
    ): DeleteLibraryItemUseCase = DeleteLibraryItemUseCase(annotationRepository, bookmarkRepository, freeNoteRepository)

    @Provides
    fun provideSaveFreeNoteUseCase(
        freeNoteRepository: FreeNoteRepository,
    ): SaveFreeNoteUseCase = SaveFreeNoteUseCase(freeNoteRepository)

    @Provides
    fun provideGetFreeNoteUseCase(
        freeNoteRepository: FreeNoteRepository,
    ): GetFreeNoteUseCase = GetFreeNoteUseCase(freeNoteRepository)

    @Provides
    fun provideDeleteFreeNoteUseCase(
        freeNoteRepository: FreeNoteRepository,
    ): DeleteFreeNoteUseCase = DeleteFreeNoteUseCase(freeNoteRepository)

    @Provides
    fun provideSearchPublicationUseCase(
        searchService: SearchService,
    ): SearchPublicationUseCase = SearchPublicationUseCase(searchService)

    @Provides
    fun provideApplyAccessibilityPresetUseCase(
        preferencesRepository: PreferencesRepository,
    ): ApplyAccessibilityPresetUseCase = ApplyAccessibilityPresetUseCase(preferencesRepository)

    @Provides
    fun provideGetStatisticsUseCase(
        readingSessionRepository: ReadingSessionRepository,
        publicationRepository: PublicationRepository,
        clock: Clock,
        preferencesRepository: PreferencesRepository,
    ): GetStatisticsUseCase = GetStatisticsUseCase(
        readingSessionRepository, publicationRepository, clock,
        refreshIntervalMs = STATISTICS_REFRESH_MS, preferencesRepository = preferencesRepository,
    )

    @Provides
    fun provideObserveLibraryCountsUseCase(
        publicationRepository: PublicationRepository,
        readingStateRepository: ReadingStateRepository,
    ): ObserveLibraryCountsUseCase = ObserveLibraryCountsUseCase(publicationRepository, readingStateRepository)

    @Provides
    fun provideGetPeriodStatisticsUseCase(
        readingSessionRepository: ReadingSessionRepository,
        publicationRepository: PublicationRepository,
        clock: Clock,
    ): GetPeriodStatisticsUseCase = GetPeriodStatisticsUseCase(readingSessionRepository, publicationRepository, clock)

    @Provides
    fun provideBackfillCoverAspectRatiosUseCase(
        publicationRepository: PublicationRepository,
        coverImageInspector: CoverImageInspector,
    ): BackfillCoverAspectRatiosUseCase = BackfillCoverAspectRatiosUseCase(publicationRepository, coverImageInspector)

    @Provides
    fun provideBackfillFinishedDatesUseCase(
        publicationRepository: PublicationRepository,
        readingStateRepository: ReadingStateRepository,
        readingSessionRepository: ReadingSessionRepository,
    ): BackfillFinishedDatesUseCase = BackfillFinishedDatesUseCase(publicationRepository, readingStateRepository, readingSessionRepository)

    @Provides
    fun provideGetReadingJournalUseCase(
        readingSessionRepository: ReadingSessionRepository,
        publicationRepository: PublicationRepository,
        clock: Clock,
    ): GetReadingJournalUseCase = GetReadingJournalUseCase(readingSessionRepository, publicationRepository, clock)

    @Provides
    fun provideGetCurrentBookUseCase(
        readingSessionRepository: ReadingSessionRepository,
        publicationRepository: PublicationRepository,
        readingStateRepository: ReadingStateRepository,
    ): GetCurrentBookUseCase = GetCurrentBookUseCase(readingSessionRepository, publicationRepository, readingStateRepository)

    @Provides
    fun provideObserveResumePublicationUseCase(
        publicationRepository: PublicationRepository,
        readingStateRepository: ReadingStateRepository,
    ): ObserveResumePublicationUseCase = ObserveResumePublicationUseCase(publicationRepository, readingStateRepository)

    @Provides
    fun provideDeleteCustomThemeUseCase(
        themeRepository: ThemeRepository,
        preferencesRepository: PreferencesRepository,
        readingStateRepository: ReadingStateRepository,
    ): DeleteCustomThemeUseCase = DeleteCustomThemeUseCase(themeRepository, preferencesRepository, readingStateRepository)

    @Provides
    @Singleton
    fun provideStatisticsExportService(
        readingSessionDao: ReadingSessionDao,
        publicationDao: PublicationDao,
        @ApplicationContext context: Context,
    ): StatisticsExportService = ExportStatisticsUseCase(readingSessionDao, publicationDao, context)

    @Provides
    fun provideGetCatalogsUseCase(
        catalogRepository: OpdsCatalogRepository,
    ): GetCatalogsUseCase = GetCatalogsUseCase(catalogRepository)

    @Provides
    fun provideAddCatalogUseCase(
        catalogRepository: OpdsCatalogRepository,
        credentialsStore: OpdsCredentialsStore,
    ): AddCatalogUseCase = AddCatalogUseCase(catalogRepository, credentialsStore)

    @Provides
    fun provideDetectCatalogUseCase(probe: CatalogProbe): DetectCatalogUseCase = DetectCatalogUseCase(probe)

    @Provides
    fun provideRemoveCatalogUseCase(
        catalogRepository: OpdsCatalogRepository,
        credentialsStore: OpdsCredentialsStore,
    ): RemoveCatalogUseCase = RemoveCatalogUseCase(catalogRepository, credentialsStore)

    @Provides
    fun provideUpdateCatalogUseCase(
        catalogRepository: OpdsCatalogRepository,
        credentialsStore: OpdsCredentialsStore,
    ): UpdateCatalogUseCase = UpdateCatalogUseCase(catalogRepository, credentialsStore)

    @Provides
    @Singleton
    fun provideBrowseOpdsFeedUseCase(
        httpClient: OpdsHttpClient,
        parser: OpdsFeedParser,
        catalogRepository: OpdsCatalogRepository,
    ): BrowseOpdsFeedUseCase = BrowseOpdsFeedUseCase(httpClient, parser, catalogRepository)

    @Provides
    fun provideSearchOpdsFeedUseCase(
        browse: BrowseOpdsFeedUseCase,
    ): SearchOpdsFeedUseCase = SearchOpdsFeedUseCase(browse)

    @Provides
    fun provideDownloadOpdsBookUseCase(
        scheduler: OpdsDownloadScheduler,
    ): DownloadOpdsBookUseCase = DownloadOpdsBookUseCase(scheduler)

    @Provides
    fun provideDownloadWebBookUseCase(
        scheduler: OpdsDownloadScheduler,
    ): DownloadWebBookUseCase = DownloadWebBookUseCase(scheduler)
}

/** Recalcul des statistiques tant que leur écran est observé (audit UX D34). */
private const val STATISTICS_REFRESH_MS = 15_000L

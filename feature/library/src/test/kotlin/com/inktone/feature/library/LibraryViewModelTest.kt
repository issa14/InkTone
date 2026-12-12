package com.inktone.feature.library

import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.usecase.ChangePublicationLanguageUseCase
import com.inktone.core.testing.fake.FakeSearchService
import com.inktone.core.testing.fake.FakeImportProgressObserver
import com.inktone.core.testing.fake.FakeImportResultsStore
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.core.testing.fake.FakeSyncAccountRepository
import com.inktone.core.testing.fake.FakeSyncNowService
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.Publication
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.ReadingState
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SyncAccount
import com.inktone.domain.model.SyncProviderId
import com.inktone.domain.service.ImportProgress
import com.inktone.domain.service.ImportSessionStore
import com.inktone.domain.usecase.DeletePublicationUseCase
import com.inktone.domain.usecase.SynchronizeNowUseCase
import com.inktone.domain.usecase.ToggleFavoriteUseCase
import com.inktone.domain.usecase.TogglePinUseCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.inktone.core.testing.fake.FakeFileStorageService
import com.inktone.core.ui.UiText
import com.inktone.domain.service.SyncFailureReason
import com.inktone.domain.service.SyncOperationResult

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun publication(id: String) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.EPUB,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 1, importDate = 0L, coverUri = "cover-$id.jpg",
    )

    private fun viewModel(
        publicationRepository: FakePublicationRepository = FakePublicationRepository(),
        preferencesRepository: FakePreferencesRepository = FakePreferencesRepository(),
        importProgressObserver: FakeImportProgressObserver = FakeImportProgressObserver(),
        syncAccountRepository: FakeSyncAccountRepository = FakeSyncAccountRepository(),
        syncNowService: FakeSyncNowService = FakeSyncNowService(),
        // Audit v1.0.0 (P5) : même StandardTestDispatcher que setMain,
        // sinon advanceUntilIdle ne voit pas le calcul de progression.
        defaultDispatcher: CoroutineDispatcher = dispatcher,
        readingStateRepository: FakeReadingStateRepository = FakeReadingStateRepository(),
        importResultsStore: FakeImportResultsStore = FakeImportResultsStore(),
        importSessionStore: ImportSessionStore = ImportSessionStore(),
    ): LibraryViewModel = LibraryViewModel(
        publicationRepository,
        readingStateRepository,
        ToggleFavoriteUseCase(publicationRepository),
        TogglePinUseCase(publicationRepository),
        ChangePublicationLanguageUseCase(publicationRepository, FakePreAnalysisStore(), FakeChapterParser()),
        DeletePublicationUseCase(publicationRepository, FakePreAnalysisStore(), FakeTtsSegmentCache(), FakePlaybackSession(), FakeSearchService(), FakeFileStorageService()),
        importProgressObserver,
        importResultsStore,
        importSessionStore,
        preferencesRepository,
        SynchronizeNowUseCase(syncNowService),
        syncAccountRepository,
        defaultDispatcher,
        TestGenreNames,
    )

    @Test
    fun `les series portent sur toute la bibliotheque quel que soit le filtre`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(
            publication("tome-1").copy(
                seriesName = "Fondation", seriesNormalizedKey = "fondation",
                seriesDisplayName = "Fondation", seriesStatus = com.inktone.domain.model.SeriesStatus.VALID,
            ),
        )
        repository.insert(
            publication("tome-2").copy(
                seriesName = "Fondation", seriesNormalizedKey = "fondation",
                seriesDisplayName = "Fondation", seriesStatus = com.inktone.domain.model.SeriesStatus.VALID,
            ),
        )
        repository.insert(publication("favori").copy(isFavorite = true))
        val viewModel = viewModel(publicationRepository = repository)
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.ChangeFilter(FilterMode.FAVORITES))
        dispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(listOf("favori"), state.publications.map { it.id })
        assertEquals(listOf("Fondation"), state.seriesGroups.map { it.displayName })
        assertEquals(listOf(2), state.seriesGroups.map { it.bookCount })
    }

    @Test
    fun `changer la langue d'un livre l'enregistre`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("pub-1"))
        val viewModel = viewModel(publicationRepository = repository)
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.ChangeLanguage("pub-1", ContentLanguage.ENGLISH))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("en", repository.getById("pub-1")!!.language)
    }

    @Test
    fun `expose les publications observees par le repository`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("pub-1"))
        val viewModel = viewModel(publicationRepository = repository)

        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.state.value.publications.size)
        assertEquals(false, viewModel.state.value.isLoading)
    }

    // ───── Rechargement de la grille (chantier V1) ─────

    @Test
    fun `la progression se met a jour sans repasser par le shimmer`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(
            publication("pub-1").copy(chapterCount = 11, chapterLengths = ChapterLengths(List(11) { 100 })),
        )
        val readingStates = FakeReadingStateRepository()
        val viewModel = viewModel(
            publicationRepository = repository,
            readingStateRepository = readingStates,
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("jamais ouvert : aucun badge", null, viewModel.state.value.progressMap["pub-1"])

        // Une position enregistrée pendant une narration en arrière-plan, sans
        // que l'utilisateur ne touche à cet écran.
        readingStates.save(
            ReadingState(
                publicationId = "pub-1",
                locator = Locator(resourceHref = "ch5.xhtml", chapterIndex = 5, charOffset = 0),
                lastReadAt = 1L,
            ),
        )
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(
            "la progression dérive d'un flux Room, elle n'attend pas un retour sur l'écran",
            // Début du chapitre 5 sur 11 chapitres de 100 caractères : 500/1100.
            45,
            viewModel.state.value.progressMap["pub-1"],
        )
        assertEquals(
            "mettre à jour un badge ne doit jamais faire clignoter la grille entière",
            false,
            viewModel.state.value.isLoading,
        )
    }

    @Test
    fun `un changement de filtre pose bien l etat de chargement`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("pub-1"))
        val viewModel = viewModel(publicationRepository = repository)
        dispatcher.scheduler.advanceUntilIdle()

        // Le contenu affiché change réellement : le shimmer est ici légitime,
        // contrairement au simple retour d'un autre écran.
        viewModel.onIntent(LibraryIntent.ChangeFilter(FilterMode.FAVORITES))

        assertTrue(viewModel.state.value.isLoading)
    }

    @Test
    fun `ouvrir une publication emet un effet de navigation`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("pub-1"))
        val viewModel = viewModel(publicationRepository = repository)
        dispatcher.scheduler.advanceUntilIdle()

        var effect: LibraryEffect? = null
        val job = launch(dispatcher) { viewModel.effects.collect { effect = it } }
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.advanceUntilIdle()
        job.cancel()
        assertTrue(effect is LibraryEffect.NavigateToReader)
        assertEquals("pub-1", (effect as LibraryEffect.NavigateToReader).publicationId)
    }

    @Test
    fun `reflete la progression d'import observee`() = runTest {
        val importProgressObserver = FakeImportProgressObserver()
        val viewModel = viewModel(importProgressObserver = importProgressObserver)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ImportProgress(), viewModel.state.value.importProgress)

        importProgressObserver.emit(ImportProgress(current = 3, total = 10, hasQueuedChunks = true))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(ImportProgress(current = 3, total = 10, hasQueuedChunks = true), viewModel.state.value.importProgress)
    }

    /**
     * Bug réel corrigé (audit UX D53) : un fichier importé seul pouvait ne
     * produire ni progression ni résumé — la progression n'était publiée
     * qu'après le fichier, et la fin d'import se détectait sur une valeur
     * déjà écrasée.
     */
    @Test
    fun `un import d un seul fichier affiche un resume a la fin meme sans progression publiee`() = runTest {
        val importProgressObserver = FakeImportProgressObserver()
        val resultsStore = FakeImportResultsStore()
        val sessionStore = ImportSessionStore().apply { setSessionId("session-1") }
        val viewModel = viewModel(
            importProgressObserver = importProgressObserver,
            importResultsStore = resultsStore,
            importSessionStore = sessionStore,
        )
        dispatcher.scheduler.advanceUntilIdle()

        // Le lot tourne, aucune progression publiée encore.
        importProgressObserver.emit(ImportProgress(isRunning = true))
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue("la bannière s'affiche dès le début", viewModel.state.value.importProgress.isActive)

        resultsStore.recordResult("session-1", "livre.epub", com.inktone.domain.usecase.ImportResult.Duplicate("pub-1"))
        importProgressObserver.emit(ImportProgress())
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.state.value.importResults.size)
    }

    @Test
    fun `la disposition suit les preferences persistees et s y reecrit`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val viewModel = viewModel(preferencesRepository = preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(LibraryLayoutMode.GRID_DETAILED, viewModel.state.value.layoutMode)

        preferencesRepository.update(preferencesRepository.get().copy(libraryLayoutMode = "LIST"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(LibraryLayoutMode.LIST, viewModel.state.value.layoutMode)

        viewModel.onIntent(LibraryIntent.SetLayoutMode(LibraryLayoutMode.GRID_COVERS))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("GRID_COVERS", preferencesRepository.get().libraryLayoutMode)
    }

    @Test
    fun `une disposition persistee inconnue retombe sur le defaut sans planter`() = runTest {
        // La colonne `libraryLayoutMode` est du TEXTE libre (aucune contrainte
        // SQL) : une valeur ecrite par une version anterieure ou plus recente
        // doit degrader proprement, jamais lever IllegalArgumentException.
        val preferencesRepository = FakePreferencesRepository()
        preferencesRepository.update(
            preferencesRepository.get().copy(libraryLayoutMode = "MODE_INEXISTANT"),
        )
        val viewModel = viewModel(preferencesRepository = preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(LibraryLayoutMode.GRID_DETAILED, viewModel.state.value.layoutMode)
    }

    // ──── Lot 19 ────

    @Test
    fun `ouvrir un livre au hasard emet une navigation vers un livre affiche`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("pub-1"))
        repository.insert(publication("pub-2"))
        val viewModel = viewModel(publicationRepository = repository)
        dispatcher.scheduler.advanceUntilIdle()

        var effect: LibraryEffect? = null
        val job = launch(dispatcher) { viewModel.effects.collect { effect = it } }
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.OpenRandomBook)
        dispatcher.scheduler.advanceUntilIdle()
        job.cancel()

        assertTrue(effect is LibraryEffect.NavigateToReader)
        assertTrue((effect as LibraryEffect.NavigateToReader).publicationId in setOf("pub-1", "pub-2"))
    }

    @Test
    fun `synchroniser sans compte emet une navigation vers la configuration`() = runTest {
        val syncNowService = FakeSyncNowService()
        val viewModel = viewModel(syncAccountRepository = FakeSyncAccountRepository(), syncNowService = syncNowService)
        dispatcher.scheduler.advanceUntilIdle()

        var effect: LibraryEffect? = null
        val job = launch(dispatcher) { viewModel.effects.collect { effect = it } }
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.SyncNow)
        dispatcher.scheduler.advanceUntilIdle()
        job.cancel()

        assertTrue(effect is LibraryEffect.NavigateToSync)
        assertEquals(0, syncNowService.callCount)
    }

    @Test
    fun `synchroniser avec compte lance la synchronisation`() = runTest {
        val syncAccountRepository = FakeSyncAccountRepository()
        syncAccountRepository.save(SyncAccount(SyncProviderId.GOOGLE_DRIVE, "issa@example.com", linkedAt = 0L))
        val syncNowService = FakeSyncNowService()
        val viewModel = viewModel(syncAccountRepository = syncAccountRepository, syncNowService = syncNowService)
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.SyncNow)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, syncNowService.callCount)
    }

    /** Audit UX B15 : rien n'indiquait qu'une synchronisation manuelle était en cours. */
    @Test
    fun `synchroniser annonce le demarrage puis le resultat`() = runTest {
        val syncAccountRepository = FakeSyncAccountRepository()
        syncAccountRepository.save(SyncAccount(SyncProviderId.GOOGLE_DRIVE, "issa@example.com", linkedAt = 0L))
        val syncNowService = FakeSyncNowService(SyncOperationResult.Failed(SyncFailureReason.NETWORK, "Hors ligne"))
        val viewModel = viewModel(syncAccountRepository = syncAccountRepository, syncNowService = syncNowService)
        dispatcher.scheduler.advanceUntilIdle()

        val effects = mutableListOf<LibraryEffect>()
        val job = launch(dispatcher) { viewModel.effects.collect { effects += it } }
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.SyncNow)
        dispatcher.scheduler.advanceUntilIdle()
        job.cancel()

        assertEquals(
            listOf(LibraryEffect.SyncStarted, LibraryEffect.SyncCompleted(SyncOperationResult.Failed(SyncFailureReason.NETWORK, "Hors ligne"))),
            effects,
        )
    }

    @Test
    fun `le message d'une synchronisation en echec donne le motif sans le texte technique`() {
        assertEquals(UiText(R.string.library_sync_done), syncResultMessage(SyncOperationResult.Success))
        assertEquals(
            UiText(R.string.library_sync_failed_network),
            syncResultMessage(SyncOperationResult.Failed(SyncFailureReason.NETWORK, "java.net.UnknownHostException: dav.example")),
        )
        assertEquals(
            UiText(R.string.library_sync_failed),
            syncResultMessage(SyncOperationResult.Failed(SyncFailureReason.UNKNOWN, " ")),
        )
    }

    // ───── Sélection multiple ─────

    private suspend fun selectionViewModel(repository: FakePublicationRepository, vararg ids: String): LibraryViewModel {
        ids.forEach { repository.insert(publication(it)) }
        return viewModel(publicationRepository = repository).also { dispatcher.scheduler.advanceUntilIdle() }
    }

    @Test
    fun `supprimer la selection retire les livres choisis et quitte la selection`() = runTest {
        val repository = FakePublicationRepository()
        val viewModel = selectionViewModel(repository, "a", "b", "c")

        viewModel.onIntent(LibraryIntent.ToggleSelection("a"))
        viewModel.onIntent(LibraryIntent.ToggleSelection("c"))
        assertEquals(setOf("a", "c"), viewModel.state.value.selectedIds)
        viewModel.onIntent(LibraryIntent.DeleteSelection)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("b"), repository.observeAll().first().map { it.id })
        assertFalse(viewModel.state.value.isSelecting)
    }

    @Test
    fun `favori de la selection - tous si l'un ne l'est pas, aucun s'ils le sont tous`() = runTest {
        val repository = FakePublicationRepository()
        val viewModel = selectionViewModel(repository, "a", "b")
        repository.setFavorite("a", true)
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryIntent.ToggleSelectionFavorite)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf(true, true), repository.observeAll().first().map { it.isFavorite })

        viewModel.onIntent(LibraryIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryIntent.ToggleSelectionFavorite)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf(false, false), repository.observeAll().first().map { it.isFavorite })
    }

    @Test
    fun `marquer comme lu de la selection - tous si l'un ne l'est pas, non lus s'ils le sont tous`() = runTest {
        val repository = FakePublicationRepository()
        val viewModel = selectionViewModel(repository, "a", "b")

        viewModel.onIntent(LibraryIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryIntent.ToggleSelectionRead)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(repository.observeAll().first().all { it.finishedAt != null })

        viewModel.onIntent(LibraryIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryIntent.ToggleSelectionRead)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(repository.observeAll().first().all { it.finishedAt == null })
    }

    @Test
    fun `tout selectionner porte sur les livres affiches et se defait au second appui`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("favori").copy(isFavorite = true))
        val viewModel = selectionViewModel(repository, "autre")
        viewModel.onIntent(LibraryIntent.ChangeFilter(FilterMode.FAVORITES))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.ToggleSelectAll)
        assertEquals(setOf("favori"), viewModel.state.value.selectedIds)
        viewModel.onIntent(LibraryIntent.ToggleSelectAll)
        assertFalse(viewModel.state.value.isSelecting)
    }

    @Test
    fun `un livre qui quitte l'affichage quitte la selection`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("favori").copy(isFavorite = true))
        val viewModel = selectionViewModel(repository, "autre")

        viewModel.onIntent(LibraryIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryIntent.ChangeFilter(FilterMode.FAVORITES))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(setOf("favori"), viewModel.state.value.selectedIds)
    }
}

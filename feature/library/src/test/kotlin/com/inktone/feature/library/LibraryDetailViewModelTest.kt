package com.inktone.feature.library

import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.domain.usecase.ChangePublicationLanguageUseCase
import com.inktone.core.testing.fake.FakeSearchService
import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.usecase.DeletePublicationUseCase
import com.inktone.domain.usecase.ToggleFavoriteUseCase
import com.inktone.domain.usecase.TogglePinUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.inktone.core.testing.fake.FakeFileStorageService

/** Lot 2a.4 — même patron que LibraryViewModelTest, filtre serveur fixé par la route. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun publication(id: String, seriesName: String? = null, subjects: List<String> = emptyList()) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.EPUB,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 1, importDate = 0L, seriesName = seriesName, subjects = subjects,
    )

    private fun buildViewModel(
        repository: FakePublicationRepository,
        readingStates: FakeReadingStateRepository = FakeReadingStateRepository(),
    ) = LibraryDetailViewModel(
        publicationRepository = repository,
        readingStateRepository = readingStates,
        toggleFavorite = ToggleFavoriteUseCase(repository),
        togglePin = TogglePinUseCase(repository),
        changeLanguage = ChangePublicationLanguageUseCase(repository, FakePreAnalysisStore(), FakeChapterParser()),
        deletePublication = DeletePublicationUseCase(repository, FakePreAnalysisStore(), FakeTtsSegmentCache(), FakePlaybackSession(), FakeSearchService(), FakeFileStorageService()),
        defaultDispatcher = dispatcher,
        genreNames = TestGenreNames,
    )

    @Test
    fun charge_uniquement_les_publications_de_la_serie_demandee() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", seriesName = "Trilogie du Vide"))
        repository.insert(publication("2", seriesName = "Trilogie du Vide"))
        repository.insert(publication("3", seriesName = "Autre série"))
        val viewModel = buildViewModel(repository)

        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.SERIES, "Trilogie du Vide"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("1", "2"), viewModel.state.value.displayedPublications.map { it.id })
    }

    @Test
    fun une_serie_s_ouvre_triee_par_tome_un_genre_garde_l_ordre_d_import() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", seriesName = "Trilogie du Vide"))
        val viewModel = buildViewModel(repository)

        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.SERIES, "Trilogie du Vide"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(LibrarySortOrder.VOLUME, viewModel.state.value.sortOrder)

        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.GENRE, "Fantasy"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(LibrarySortOrder.RECENTLY_ADDED, viewModel.state.value.sortOrder)
    }

    @Test
    fun charge_uniquement_les_publications_du_genre_demande() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", subjects = listOf("Fantasy")))
        repository.insert(publication("2", subjects = listOf("SF")))
        val viewModel = buildViewModel(repository)

        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.GENRE, "FANTASY"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("1"), viewModel.state.value.displayedPublications.map { it.id })
    }

    @Test
    fun la_progression_suit_les_positions_enregistrees_apres_l_ouverture_de_l_ecran() = runTest {
        // Avant le correctif, les positions n'étaient lues qu'à l'émission
        // du flux des publications : pour un tag, revenir du Lecteur
        // laissait l'ancien pourcentage. PDF : progression = page / pages,
        // indépendante des longueurs de chapitres.
        val repository = FakePublicationRepository()
        repository.insert(
            publication("1", subjects = listOf("Fantasy")).copy(format = PublicationFormat.PDF, chapterCount = 10),
        )
        val readingStates = FakeReadingStateRepository()
        readingStates.save(ReadingState("1", Locator("page-4", chapterIndex = 4, charOffset = 0), lastReadAt = 0L))
        val viewModel = buildViewModel(repository, readingStates)

        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.GENRE, "FANTASY"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(40, viewModel.state.value.progressMap["1"])

        readingStates.save(ReadingState("1", Locator("page-9", chapterIndex = 9, charOffset = 0), lastReadAt = 1L))
        dispatcher.scheduler.advanceUntilIdle()

        // Dernière page d'un PDF de 10 : le livre est lu (audit UX A19).
        assertEquals(100, viewModel.state.value.progressMap["1"])
    }

    @Test
    fun l_appui_long_entre_en_selection_puis_la_deselectionne() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", seriesName = "S"))
        repository.insert(publication("2", seriesName = "S"))
        val viewModel = buildViewModel(repository)
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.SERIES, "S"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryDetailIntent.ToggleSelection("1"))
        assertTrue(viewModel.state.value.isSelecting)
        assertEquals(setOf("1"), viewModel.state.value.selectedIds)

        viewModel.onIntent(LibraryDetailIntent.ToggleSelection("1"))
        assertFalse(viewModel.state.value.isSelecting)
        assertEquals(emptySet<String>(), viewModel.state.value.selectedIds)
    }

    @Test
    fun tout_selectionner_prend_l_affichage_et_le_second_geste_vide() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", seriesName = "S"))
        repository.insert(publication("2", seriesName = "S"))
        val viewModel = buildViewModel(repository)
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.SERIES, "S"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll)
        assertEquals(setOf("1", "2"), viewModel.state.value.selectedIds)

        viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll)
        assertEquals(emptySet<String>(), viewModel.state.value.selectedIds)
    }

    @Test
    fun un_livre_qui_quitte_l_affichage_quitte_la_selection() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", subjects = listOf("Fantasy")))
        repository.insert(publication("2", subjects = listOf("Fantasy")))
        val viewModel = buildViewModel(repository)
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.GENRE, "FANTASY"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll)
        assertEquals(setOf("1", "2"), viewModel.state.value.selectedIds)

        // La recherche réduit l'affichage au seul « Titre 1 ».
        viewModel.onIntent(LibraryDetailIntent.SetSearchQuery("Titre 1"))
        assertEquals(setOf("1"), viewModel.state.value.selectedIds)
    }

    @Test
    fun les_actions_de_selection_s_appliquent_aux_livres_selectionnes() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", seriesName = "S"))
        repository.insert(publication("2", seriesName = "S"))
        val viewModel = buildViewModel(repository)
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.SERIES, "S"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryDetailIntent.ToggleSelectionFavorite)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(emptySet<String>(), viewModel.state.value.selectedIds)
        assertTrue(repository.getById("1")!!.isFavorite)
        assertTrue(repository.getById("2")!!.isFavorite)

        viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryDetailIntent.ToggleSelectionPin)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(repository.getById("1")!!.isPinned)
        assertTrue(repository.getById("2")!!.isPinned)
    }

    @Test
    fun supprimer_la_selection_supprime_les_livres() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", seriesName = "S"))
        repository.insert(publication("2", seriesName = "S"))
        val viewModel = buildViewModel(repository)
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.SERIES, "S"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryDetailIntent.ToggleSelection("1"))
        viewModel.onIntent(LibraryDetailIntent.DeleteSelection)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(emptySet<String>(), viewModel.state.value.selectedIds)
        assertEquals(null, repository.getById("1"))
        assertEquals("2", repository.getById("2")!!.id)
    }

    @Test
    fun marquer_comme_lu_bascule_la_selection_puis_la_redeferme() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("1", seriesName = "S"))
        repository.insert(publication("2", seriesName = "S"))
        val viewModel = buildViewModel(repository)
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.SERIES, "S"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryDetailIntent.ToggleSelectionRead)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(repository.getById("1")!!.finishedAt != null)
        assertTrue(repository.getById("2")!!.finishedAt != null)
        assertEquals(emptySet<String>(), viewModel.state.value.selectedIds)

        // Tout est déjà lu : le second geste repasse à non lu.
        viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll)
        viewModel.onIntent(LibraryDetailIntent.ToggleSelectionRead)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, repository.getById("1")!!.finishedAt)
        assertEquals(null, repository.getById("2")!!.finishedAt)
    }
}

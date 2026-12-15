package com.inktone.feature.library

import com.inktone.core.testing.fake.FakeFileStorageService
import com.inktone.core.testing.fake.FakeImportProgressObserver
import com.inktone.core.testing.fake.FakeImportResultsStore
import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeSearchService
import com.inktone.core.testing.fake.FakeSyncAccountRepository
import com.inktone.core.testing.fake.FakeSyncNowService
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.TagCoverage
import com.inktone.domain.service.ImportSessionStore
import com.inktone.domain.usecase.DeletePublicationUseCase
import com.inktone.domain.usecase.SynchronizeNowUseCase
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Étiquettes : feuille sur un livre ou une sélection, écran Étiquettes, détail d'une étiquette. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryTagsTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun book(id: String, vararg tags: String, title: String = "Titre $id", importDate: Long = 0L) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 1, importDate = importDate, tags = tags.toList(),
    )

    private fun deletePublication(repository: FakePublicationRepository) =
        DeletePublicationUseCase(repository, FakePreAnalysisStore(), FakeTtsSegmentCache(), FakePlaybackSession(), FakeSearchService(), FakeFileStorageService())

    private fun libraryViewModel(repository: FakePublicationRepository) = LibraryViewModel(
        repository,
        FakeReadingStateRepository(),
        ToggleFavoriteUseCase(repository),
        TogglePinUseCase(repository),
        deletePublication(repository),
        FakeImportProgressObserver(),
        FakeImportResultsStore(),
        ImportSessionStore(),
        FakePreferencesRepository(),
        SynchronizeNowUseCase(FakeSyncNowService()),
        FakeSyncAccountRepository(),
        dispatcher,
        TestGenreNames,
    )

    private fun detailViewModel(repository: FakePublicationRepository) = LibraryDetailViewModel(
        publicationRepository = repository,
        readingStateRepository = FakeReadingStateRepository(),
        toggleFavorite = ToggleFavoriteUseCase(repository),
        togglePin = TogglePinUseCase(repository),
        deletePublication = deletePublication(repository),
        defaultDispatcher = dispatcher,
        genreNames = TestGenreNames,
    )

    private fun LibraryUiState.coverageOf(name: String) = tagEditor!!.options.single { it.name == name }.coverage

    @Test
    fun la_feuille_d_un_livre_propose_toutes_les_etiquettes_et_applique_chaque_coche() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(book("1", "Club"))
        repository.insert(book("2", "Prêté"))
        val viewModel = libraryViewModel(repository)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.state.value.hasTags)

        viewModel.onIntent(LibraryIntent.OpenTagEditor("1"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(TagCoverage.ALL, viewModel.state.value.coverageOf("Club"))
        assertEquals(TagCoverage.NONE, viewModel.state.value.coverageOf("Prêté"))
        assertEquals("Titre 1", viewModel.state.value.tagEditor!!.singleTitle)

        viewModel.onIntent(LibraryIntent.SetTag("Prêté", tagged = true))
        viewModel.onIntent(LibraryIntent.SetTag("À relire", tagged = true))
        viewModel.onIntent(LibraryIntent.SetTag("Club", tagged = false))
        dispatcher.scheduler.advanceUntilIdle()

        // Trois coches enchaînées : aucune ne perd celle d'avant.
        assertEquals(listOf("Prêté", "À relire"), repository.getById("1")!!.tags)
        assertEquals(TagCoverage.ALL, viewModel.state.value.coverageOf("À relire"))

        viewModel.onIntent(LibraryIntent.CloseTagEditor)
        dispatcher.scheduler.advanceUntilIdle()
        assertNull(viewModel.state.value.tagEditor)
    }

    @Test
    fun une_selection_etiquetee_est_quittee_a_la_fermeture_mais_pas_sans_changement() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(book("1", "Club"))
        repository.insert(book("2"))
        val viewModel = libraryViewModel(repository)
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onIntent(LibraryIntent.ToggleSelectAll)

        viewModel.onIntent(LibraryIntent.OpenSelectionTagEditor)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(TagCoverage.SOME, viewModel.state.value.coverageOf("Club"))
        assertEquals(2, viewModel.state.value.tagEditor!!.publicationIds.size)
        assertNull(viewModel.state.value.tagEditor!!.singleTitle)

        // Ouverte puis refermée sans rien changer : la sélection reste.
        viewModel.onIntent(LibraryIntent.CloseTagEditor)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(setOf("1", "2"), viewModel.state.value.selectedIds)

        viewModel.onIntent(LibraryIntent.OpenSelectionTagEditor)
        viewModel.onIntent(LibraryIntent.SetTag("Club", tagged = true))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(TagCoverage.ALL, viewModel.state.value.coverageOf("Club"))
        viewModel.onIntent(LibraryIntent.CloseTagEditor)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("Club"), repository.getById("2")!!.tags)
        assertFalse(viewModel.state.value.isSelecting)
    }

    @Test
    fun la_recherche_de_la_bibliotheque_trouve_un_livre_par_son_etiquette() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(book("1", "Club de lecture", title = "Dune"))
        repository.insert(book("2", title = "Germinal"))
        val viewModel = libraryViewModel(repository)
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryIntent.SetSearchActive(true))
        viewModel.onIntent(LibraryIntent.SetSearchQuery("club"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("1"), viewModel.state.value.displayedPublications.map { it.id })
    }

    @Test
    fun l_ecran_etiquettes_compte_les_livres_et_les_illustre() {
        val state = tagsUiState(
            listOf(book("1", "Club", importDate = 1), book("2", "club", "Prêté", importDate = 2), book("3")),
        )

        assertEquals(listOf("Club" to 2, "Prêté" to 1), state.tags.map { it.name to it.count })
        assertEquals(listOf("2", "1"), state.tags.first().covers.map { it.id })
    }

    @Test
    fun le_detail_d_une_etiquette_suit_son_renommage_et_annonce_les_etiquettes_existantes() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(book("1", "SF"))
        repository.insert(book("2", "Science-fiction"))
        repository.insert(book("3", "Prêté"))
        val viewModel = detailViewModel(repository)

        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.TAG, "SF"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("1"), viewModel.state.value.displayedPublications.map { it.id })
        assertEquals(listOf("Prêté", "Science-fiction", "SF"), viewModel.state.value.libraryTags)

        viewModel.onIntent(LibraryDetailIntent.RenameTag("Science-fiction"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("Science-fiction", viewModel.state.value.value)
        assertEquals(setOf("1", "2"), viewModel.state.value.displayedPublications.map { it.id }.toSet())

        // Rotation : l'écran rejoue le chargement avec le nom de la route, l'ancien.
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.TAG, "SF"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("Science-fiction", viewModel.state.value.value)
        assertFalse(viewModel.state.value.isLoading)
    }

    @Test
    fun supprimer_l_etiquette_affichee_vide_le_detail_sans_retirer_les_livres() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(book("1", "Club", "Prêté"))
        val viewModel = detailViewModel(repository)
        viewModel.onIntent(LibraryDetailIntent.Load(LibraryDetailCategory.TAG, "Club"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(LibraryDetailIntent.DeleteTag)
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.state.value.publications.isEmpty())
        assertEquals(listOf("Prêté"), repository.getById("1")!!.tags)
    }
}

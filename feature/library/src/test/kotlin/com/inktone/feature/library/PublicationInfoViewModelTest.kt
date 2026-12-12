package com.inktone.feature.library

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.usecase.OverridePublicationSeriesUseCase
import com.inktone.domain.usecase.UpdatePublicationMetadataUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

@OptIn(ExperimentalCoroutinesApi::class)
class PublicationInfoViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun publication() = Publication(
        id = "book-1", title = "Titre", authors = listOf("Auteur un", "Auteur deux"),
        format = PublicationFormat.EPUB, fileUri = "content://fake/1", fileHash = "hash-1",
        fileSize = 100L, chapterCount = 10, importDate = 0L,
    )

    @Test
    fun charge_le_titre_et_les_auteurs_du_livre() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = PublicationInfoViewModel(repository, UpdatePublicationMetadataUseCase(repository), OverridePublicationSeriesUseCase(repository))

        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("Titre", viewModel.state.value.title)
        assertEquals("Auteur un\nAuteur deux", viewModel.state.value.authorsText)
        assertFalse(viewModel.state.value.isLoading)
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun un_titre_blanc_desactive_l_enregistrement() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = PublicationInfoViewModel(repository, UpdatePublicationMetadataUseCase(repository), OverridePublicationSeriesUseCase(repository))

        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onIntent(PublicationInfoIntent.SetTitle("   "))

        assertFalse(viewModel.state.value.canSave)
    }

    @Test
    fun enregistre_le_titre_et_les_auteurs_normalises_puis_se_ferme() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = PublicationInfoViewModel(repository, UpdatePublicationMetadataUseCase(repository), OverridePublicationSeriesUseCase(repository))
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetTitle("  Nouveau titre  "))
        viewModel.onIntent(PublicationInfoIntent.SetAuthors("Seul auteur\n\n"))
        viewModel.onIntent(PublicationInfoIntent.Save)
        dispatcher.scheduler.advanceUntilIdle()

        val changed = repository.getById("book-1")!!
        assertEquals("Nouveau titre", changed.title)
        assertEquals(listOf("Seul auteur"), changed.authors)
        assertTrue(changed.metadataUpdatedAt!! > 0L)
        assertEquals(PublicationInfoEffect.Saved, viewModel.effects.first())
    }

    @Test
    fun la_serie_saisie_est_enregistree_comme_decision_manuelle() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = PublicationInfoViewModel(
            repository, UpdatePublicationMetadataUseCase(repository), OverridePublicationSeriesUseCase(repository),
        )
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetSeries("Harry Potter"))
        viewModel.onIntent(PublicationInfoIntent.SetSeriesIndex("3"))
        viewModel.onIntent(PublicationInfoIntent.Save)
        dispatcher.scheduler.advanceUntilIdle()

        val saved = repository.getById("book-1")!!
        assertEquals("Harry Potter", saved.seriesName)
        assertEquals(3f, saved.seriesIndex)
        assertEquals("harry potter", saved.seriesNormalizedKey)
        assertTrue(saved.seriesManualOverride)
    }

    @Test
    fun un_tome_illisible_bloque_l_enregistrement() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = PublicationInfoViewModel(
            repository, UpdatePublicationMetadataUseCase(repository), OverridePublicationSeriesUseCase(repository),
        )
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetSeriesIndex("trois"))

        assertFalse(viewModel.state.value.isSeriesIndexValid)
    }

    @Test
    fun le_tome_decimal_est_accepte_avec_une_virgule() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = PublicationInfoViewModel(
            repository, UpdatePublicationMetadataUseCase(repository), OverridePublicationSeriesUseCase(repository),
        )
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetSeries("Saga"))
        viewModel.onIntent(PublicationInfoIntent.SetSeriesIndex("1,5"))
        viewModel.onIntent(PublicationInfoIntent.Save)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1.5f, repository.getById("book-1")!!.seriesIndex)
    }

    @Test
    fun un_livre_introuvable_emette_une_fermeture() = runTest(dispatcher) {
        val repository = FakePublicationRepository()
        val viewModel = PublicationInfoViewModel(repository, UpdatePublicationMetadataUseCase(repository), OverridePublicationSeriesUseCase(repository))

        viewModel.onIntent(PublicationInfoIntent.Load("absent"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(PublicationInfoEffect.Missing, viewModel.effects.first())
    }
}

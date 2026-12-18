package com.inktone.feature.library

import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesSource
import com.inktone.domain.usecase.ChangePublicationLanguageUseCase
import com.inktone.domain.usecase.OverridePublicationSeriesUseCase
import com.inktone.domain.usecase.UpdatePublicationMetadataUseCase
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

    private fun viewModel(repository: FakePublicationRepository) = PublicationInfoViewModel(
        repository,
        UpdatePublicationMetadataUseCase(repository),
        ChangePublicationLanguageUseCase(repository, FakePreAnalysisStore(), FakeChapterParser()),
        OverridePublicationSeriesUseCase(repository),
    )

    private fun publication(language: String? = null, series: String? = null, derivedIndex: Float? = null) = Publication(
        id = "book-1", title = "Titre", authors = listOf("Auteur un", "Auteur deux"), language = language,
        seriesName = series, seriesDisplayName = series, seriesNormalizedKey = series?.lowercase(),
        seriesSource = series?.let { SeriesSource.METADATA }, seriesDerivedIndex = derivedIndex,
        format = PublicationFormat.EPUB, fileUri = "content://fake/1", fileHash = "hash-1",
        fileSize = 100L, chapterCount = 10, importDate = 0L,
    )

    @Test
    fun charge_le_titre_et_les_auteurs_du_livre() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = viewModel(repository)

        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("Titre", viewModel.state.value.title)
        assertEquals("Auteur un\nAuteur deux", viewModel.state.value.authorsText)
        assertFalse(viewModel.state.value.isLoading)
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun suit_le_livre_en_base_pour_la_couverture_sans_toucher_au_formulaire() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = viewModel(repository)
        val collector = backgroundScope.launch { viewModel.publication.collect {} }

        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onIntent(PublicationInfoIntent.SetTitle("Titre corrigé"))
        repository.setCover("book-1", "file://choisie.jpg", 0.66f, chosen = true)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("file://choisie.jpg", viewModel.publication.value?.coverUri)
        assertEquals("Titre corrigé", viewModel.state.value.title)
        collector.cancel()
    }

    @Test
    fun un_titre_blanc_desactive_l_enregistrement() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = viewModel(repository)

        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onIntent(PublicationInfoIntent.SetTitle("   "))

        assertFalse(viewModel.state.value.canSave)
    }

    @Test
    fun enregistre_le_titre_et_les_auteurs_normalises_puis_se_ferme() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication()) }
        val viewModel = viewModel(repository)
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
    fun un_livre_introuvable_emette_une_fermeture() = runTest(dispatcher) {
        val repository = FakePublicationRepository()
        val viewModel = viewModel(repository)

        viewModel.onIntent(PublicationInfoIntent.Load("absent"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(PublicationInfoEffect.Missing, viewModel.effects.first())
    }

    @Test
    fun enregistre_la_langue_choisie() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication(language = "fr")) }
        val viewModel = viewModel(repository)
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(ContentLanguage.FRENCH, viewModel.state.value.language)
        viewModel.onIntent(PublicationInfoIntent.SetLanguage(ContentLanguage.ENGLISH))
        viewModel.onIntent(PublicationInfoIntent.Save)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("en", repository.getById("book-1")!!.language)
    }

    @Test
    fun corriger_le_titre_ne_reecrit_pas_la_langue_declaree() = runTest(dispatcher) {
        // « de » n'est pas prise en charge : le livre est traité en français sans que
        // la langue déclarée soit réécrite tant que l'utilisateur ne la choisit pas.
        val repository = FakePublicationRepository().apply { insert(publication(language = "de")) }
        val viewModel = viewModel(repository)
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetTitle("Autre titre"))
        viewModel.onIntent(PublicationInfoIntent.Save)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("de", repository.getById("book-1")!!.language)
    }

    @Test
    fun charge_la_serie_et_le_tome_affiches() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication(series = "Dune", derivedIndex = 1.5f)) }
        val viewModel = viewModel(repository)
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("Dune", viewModel.state.value.seriesName)
        assertEquals("1,5", viewModel.state.value.volumeText)
        assertFalse(viewModel.state.value.showManualSeriesNote)
    }

    @Test
    fun modifier_la_serie_pose_une_correction_manuelle() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication(series = "Dune", derivedIndex = 1f)) }
        val viewModel = viewModel(repository)
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetVolume("2.5"))
        assertTrue(viewModel.state.value.showManualSeriesNote)
        viewModel.onIntent(PublicationInfoIntent.Save)
        dispatcher.scheduler.advanceUntilIdle()

        val saved = repository.getById("book-1")!!
        assertTrue(saved.seriesManualOverride)
        assertEquals(2.5f, saved.seriesEffectiveIndex)
        assertEquals("Dune", saved.seriesName)
    }

    @Test
    fun corriger_le_titre_ne_verrouille_pas_la_serie() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication(series = "Dune", derivedIndex = 1f)) }
        val viewModel = viewModel(repository)
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetTitle("Autre titre"))
        viewModel.onIntent(PublicationInfoIntent.Save)
        dispatcher.scheduler.advanceUntilIdle()

        assertFalse(repository.getById("book-1")!!.seriesManualOverride)
    }

    @Test
    fun un_tome_invalide_desactive_l_enregistrement() = runTest(dispatcher) {
        val repository = FakePublicationRepository().apply { insert(publication(series = "Dune")) }
        val viewModel = viewModel(repository)
        viewModel.onIntent(PublicationInfoIntent.Load("book-1"))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(PublicationInfoIntent.SetVolume("deux"))
        assertFalse(viewModel.state.value.canSave)
        viewModel.onIntent(PublicationInfoIntent.SetVolume("-1"))
        assertFalse(viewModel.state.value.canSave)
        viewModel.onIntent(PublicationInfoIntent.SetVolume("2"))
        assertTrue(viewModel.state.value.canSave)
    }
}

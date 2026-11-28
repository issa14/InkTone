package com.inktone.feature.reader

import com.inktone.domain.model.ReadingState
import com.inktone.feature.reader.ReaderNavigationTestBook.PUBLICATION_ID
import com.inktone.feature.reader.ReaderNavigationTestBook.locator
import com.inktone.feature.reader.navigation.NavigationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * Lot Détour, tâche 2 — en mode Normal, toutes les navigations écrivent la position comme
 * avant le passage par `ReadingNavigationReducer` ; la restauration à l'ouverture, elle,
 * n'écrit plus (la position est déjà engagée).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelNavigationModeTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private suspend fun TestScope.openAt(chapterIndex: Int, sentenceIndex: Int): Pair<ReaderViewModel, CountingReadingStateRepository> {
        val repository = CountingReadingStateRepository()
        repository.save(ReadingState(PUBLICATION_ID, locator(chapterIndex, sentenceIndex), lastReadAt = 1L))
        val viewModel = ReaderNavigationTestBook.buildViewModel(repository)
        viewModel.onIntent(ReaderIntent.OpenPublication(PUBLICATION_ID))
        // Le minuteur de session se relance sans fin : laissé actif, un échec d'assertion
        // ferait boucler la vidange finale de runTest au lieu de remonter.
        dispatcher.scheduler.runCurrent()
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.advanceTimeBy(100)
        dispatcher.scheduler.runCurrent()
        return viewModel to repository
    }

    private fun TestScope.settle(viewModel: ReaderViewModel) {
        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    private suspend fun CountingReadingStateRepository.committed() = get(PUBLICATION_ID)!!.locator

    @Test
    fun la_restauration_a_l_ouverture_n_ecrit_pas() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(1, 4)
        settle(viewModel)

        assertEquals(1, repository.writes) // l'état initial posé par le test
        assertEquals(1, viewModel.state.value.currentChapterIndex)
        assertEquals(4, viewModel.state.value.currentSentenceIndex)
        assertEquals(1L, repository.get(PUBLICATION_ID)!!.lastReadAt)
        assertEquals(NavigationMode.Normal, viewModel.state.value.navigationMode)
    }

    @Test
    fun chapitre_suivant_ecrit_la_position() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(0, 3)
        viewModel.onIntent(ReaderIntent.NextChapter)
        settle(viewModel)
        assertEquals(locator(1, 0), repository.committed())
    }

    @Test
    fun chapitre_precedent_ecrit_la_position() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(2, 3)
        viewModel.onIntent(ReaderIntent.PreviousChapter)
        settle(viewModel)
        assertEquals(locator(1, 0), repository.committed())
    }

    @Test
    fun le_sommaire_ecrit_la_position() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(0, 3)
        viewModel.onIntent(ReaderIntent.JumpToChapter(2))
        settle(viewModel)
        assertEquals(locator(2, 0), repository.committed())
    }

    @Test
    fun un_resultat_de_recherche_ecrit_la_position() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(0, 3)
        viewModel.onIntent(ReaderIntent.GoToSearchResult(resourceHref = ReaderNavigationTestBook.href(2), chapterIndex = 2, charOffset = 120))
        settle(viewModel)
        assertEquals(locator(2, 6), repository.committed())
    }

    @Test
    fun la_phrase_suivante_ecrit_la_position() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(0, 3)
        viewModel.onIntent(ReaderIntent.SkipToNextSentence)
        settle(viewModel)
        assertEquals(locator(0, 4), repository.committed())
    }

    @Test
    fun le_defilement_ecrit_la_position_apres_le_debounce() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(0, 3)
        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(8))
        settle(viewModel)
        assertEquals(locator(0, 8), repository.committed())
        assertEquals(NavigationMode.Normal, viewModel.state.value.navigationMode)
    }

    @Test
    fun le_defilement_avec_index_de_page_ecrit_comme_avant_en_mode_normal() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(0, 3)
        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(8, pageIndex = 4, detourTargetPageIndex = 1))
        settle(viewModel)
        assertEquals(locator(0, 8), repository.committed())
        assertEquals(NavigationMode.Normal, viewModel.state.value.navigationMode)
    }

    /** Lot Détour, tâche 6 — un réglage du livre n'est pas une lecture : `lastReadAt` ne bouge pas. */
    @Test
    fun un_reglage_du_livre_ne_touche_pas_lastReadAt() = runTest(dispatcher) {
        val (viewModel, repository) = openAt(1, 4)
        viewModel.onIntent(ReaderIntent.SetOverrides(com.inktone.domain.model.ReadingOverrides(fontSize = 22)))
        settle(viewModel)

        val saved = repository.get(PUBLICATION_ID)!!
        assertEquals(22, saved.overrides?.fontSize)
        assertEquals(1L, saved.lastReadAt)
        assertEquals(locator(1, 4), saved.locator)
    }
}

package com.inktone.feature.reader

import androidx.lifecycle.SavedStateHandle
import com.inktone.domain.model.ReadingState
import com.inktone.feature.reader.ReaderNavigationTestBook.PUBLICATION_ID
import com.inktone.feature.reader.ReaderNavigationTestBook.href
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lot Détour, tâche 5 — note ouverte depuis l'onglet Notes, et mort du processus. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelNotesTabDetourTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun noteRoute(asDetour: Boolean) = ReaderIntent.OpenPublication(
        publicationId = PUBLICATION_ID,
        targetResourceHref = href(2),
        targetChapterIndex = 2,
        targetCharOffset = 100,
        flashOnArrival = true,
        asDetour = asDetour,
    )

    private suspend fun TestScope.open(
        intent: ReaderIntent.OpenPublication,
        committedAt: Pair<Int, Int>? = 0 to 3,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): Triple<ReaderViewModel, CountingReadingStateRepository, Int> {
        val repository = CountingReadingStateRepository()
        committedAt?.let { (c, i) -> repository.save(ReadingState(PUBLICATION_ID, locator(c, i), lastReadAt = 1L)) }
        val writesBefore = repository.writes
        val viewModel = ReaderNavigationTestBook.buildViewModel(repository, savedStateHandle = savedStateHandle)
        viewModel.onIntent(intent)
        dispatcher.scheduler.runCurrent()
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()
        return Triple(viewModel, repository, writesBefore)
    }

    @Test
    fun une_note_de_l_onglet_notes_ouvre_un_detour_sans_ecrire() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val (viewModel, repository, writesBefore) = open(noteRoute(asDetour = true), savedStateHandle = handle)

        val mode = viewModel.state.value.navigationMode as NavigationMode.Detour
        assertEquals(locator(0, 3), mode.returnAnchor)
        assertTrue("le Retour système ramène à l'onglet Notes", mode.openedFromOutside)
        assertEquals(2, viewModel.state.value.currentChapterIndex)
        assertEquals(5, viewModel.state.value.currentSentenceIndex)
        assertEquals(writesBefore, repository.writes)
        assertEquals(locator(0, 3), repository.get(PUBLICATION_ID)!!.locator)
        assertEquals(true, handle.get<Boolean>(ReaderViewModel.KEY_ROUTE_TARGET_APPLIED))
    }

    @Test
    fun une_cible_de_citation_conserve_le_defilement_de_page_du_locator() = runTest(dispatcher) {
        val target = noteRoute(asDetour = true).copy(targetPageOffsetY = 0.4f)
        val (viewModel, _, _) = open(target)

        assertEquals(0.4f, viewModel.state.value.pageOffsetY, 0.0001f)
    }

    @Test
    fun apres_une_mort_du_processus_la_note_n_est_pas_reappliquee() = runTest(dispatcher) {
        val handle = SavedStateHandle(mapOf(ReaderViewModel.KEY_ROUTE_TARGET_APPLIED to true))
        val (viewModel, repository, writesBefore) = open(noteRoute(asDetour = true), savedStateHandle = handle)

        assertEquals(NavigationMode.Normal, viewModel.state.value.navigationMode)
        assertEquals(0, viewModel.state.value.currentChapterIndex)
        assertEquals(3, viewModel.state.value.currentSentenceIndex)
        assertEquals(writesBefore, repository.writes)
    }

    @Test
    fun une_cible_hors_onglet_notes_ecrit_comme_avant() = runTest(dispatcher) {
        val (viewModel, repository, _) = open(noteRoute(asDetour = false))

        assertEquals(NavigationMode.Normal, viewModel.state.value.navigationMode)
        assertEquals(locator(2, 5), repository.get(PUBLICATION_ID)!!.locator)
    }

    @Test
    fun un_livre_jamais_ouvert_s_ouvre_sur_la_note_sans_detour() = runTest(dispatcher) {
        val (viewModel, repository, _) = open(noteRoute(asDetour = true), committedAt = null)

        assertEquals(NavigationMode.Normal, viewModel.state.value.navigationMode)
        assertTrue(viewModel.state.value.currentChapterIndex == 2)
        assertEquals(locator(2, 5), repository.get(PUBLICATION_ID)!!.locator)
    }
}

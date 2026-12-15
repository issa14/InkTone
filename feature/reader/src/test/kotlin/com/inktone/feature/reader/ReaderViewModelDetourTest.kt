package com.inktone.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.inktone.core.ui.UiText
import com.inktone.domain.model.ReadingState
import com.inktone.feature.reader.ReaderNavigationTestBook.PUBLICATION_ID
import com.inktone.feature.reader.ReaderNavigationTestBook.locator
import com.inktone.feature.reader.navigation.NavigationMode
import com.inktone.feature.reader.navigation.ViewportPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lot Détour, tâche 4 — notes et signets ouverts depuis le panneau du Lecteur. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelDetourTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private class Opened(val viewModel: ReaderViewModel, val repository: CountingReadingStateRepository, val writesAtOpen: Int)

    private val narrationEngine = ReaderNavigationTestBook.HangingTtsEngine()

    private suspend fun TestScope.openAt(chapterIndex: Int, sentenceIndex: Int): Opened {
        val repository = CountingReadingStateRepository()
        repository.save(ReadingState(PUBLICATION_ID, locator(chapterIndex, sentenceIndex), lastReadAt = 1L))
        val viewModel = ReaderNavigationTestBook.buildViewModel(repository, narrationEngine = narrationEngine)
        viewModel.onIntent(ReaderIntent.OpenPublication(PUBLICATION_ID))
        // Le minuteur de session se relance sans fin : laissé actif, un échec d'assertion
        // ferait boucler la vidange finale de runTest au lieu de remonter.
        dispatcher.scheduler.runCurrent()
        viewModel.cancelCheckpointTimerForTest()
        advance()
        return Opened(viewModel, repository, repository.writes)
    }

    private fun TestScope.advance() {
        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()
    }

    private fun TestScope.finish(viewModel: ReaderViewModel) {
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    private fun TestScope.stopNarration(viewModel: ReaderViewModel) {
        viewModel.onIntent(ReaderIntent.Pause)
        dispatcher.scheduler.runCurrent()
        finish(viewModel)
    }

    /** La synthèse tourne sur un vrai dispatcher : attente en temps réel, bornée. */
    private fun awaitRealTime(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition non atteinte en 5 s" }
            dispatcher.scheduler.runCurrent()
            Thread.sleep(20)
        }
    }

    private val Opened.state get() = viewModel.state.value
    private suspend fun Opened.committed() = repository.get(PUBLICATION_ID)!!.locator
    private val Opened.newWrites get() = repository.writes - writesAtOpen

    @Test
    fun ouvrir_une_note_entre_en_detour_sans_ecrire() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 5)))
        advance()

        val mode = o.state.navigationMode as NavigationMode.Detour
        assertEquals(locator(0, 3), mode.returnAnchor)
        assertEquals(ViewportPosition(2, 5, charOffset = 100), mode.target)
        assertFalse("ouvert dans le Lecteur, le Retour système ramène à l'ancre", mode.openedFromOutside)
        assertEquals(UiText(R.string.nav_back_to_reading_at, UiText.Verbatim("Chapitre 0")), detourReturnText(o.state.detourReturnLabel))
        assertEquals(2, o.state.currentChapterIndex)
        assertEquals(5, o.state.currentSentenceIndex)
        assertEquals(locator(0, 3), o.committed())
        assertEquals(0, o.newWrites)
        assertEquals(1L, o.repository.get(PUBLICATION_ID)!!.lastReadAt)
        finish(o.viewModel)
    }

    @Test
    fun ouvrir_une_note_engage_d_abord_un_defilement_en_attente() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.UpdateScrollPosition(6))
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 5)))
        advance()

        assertEquals(locator(0, 6), o.committed())
        assertEquals(locator(0, 6), (o.state.navigationMode as NavigationMode.Detour).returnAnchor)
        finish(o.viewModel)
    }

    @Test
    fun defiler_deux_pages_en_detour_n_ecrit_rien() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 2)))
        advance()
        val writes = o.repository.writes

        o.viewModel.onIntent(ReaderIntent.UpdateScrollPosition(6, pageIndex = 3, detourTargetPageIndex = 1))
        advance()

        assertEquals(writes, o.repository.writes)
        assertTrue(o.state.navigationMode is NavigationMode.Detour)
        assertEquals(6, o.state.currentSentenceIndex)
        assertEquals(locator(0, 3), o.committed())
        finish(o.viewModel)
    }

    @Test
    fun trois_pages_au_dela_de_la_note_adoptent_la_position_affichee() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 2)))
        advance()

        o.viewModel.onIntent(ReaderIntent.UpdateScrollPosition(8, pageIndex = 4, detourTargetPageIndex = 1))
        advance()

        assertEquals(NavigationMode.Normal, o.state.navigationMode)
        assertEquals(locator(2, 8), o.committed())
        finish(o.viewModel)
    }

    @Test
    fun chapitre_suivant_en_detour_adopte() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(1, 2)))
        advance()

        o.viewModel.onIntent(ReaderIntent.NextChapter)
        advance()

        assertEquals(NavigationMode.Normal, o.state.navigationMode)
        assertEquals(locator(2, 0), o.committed())
        finish(o.viewModel)
    }

    @Test
    fun une_seconde_note_conserve_l_ancre_d_origine() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(1, 2)))
        advance()
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 7)))
        advance()

        val mode = o.state.navigationMode as NavigationMode.Detour
        assertEquals(locator(0, 3), mode.returnAnchor)
        assertEquals(ViewportPosition(2, 7, charOffset = 140), mode.target)
        assertEquals(locator(0, 3), o.committed())
        finish(o.viewModel)
    }

    @Test
    fun la_puce_ramene_a_l_ancre_sans_ecrire() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 5)))
        advance()
        val writes = o.repository.writes

        o.viewModel.onIntent(ReaderIntent.ReturnToDetourAnchor)
        advance()

        assertEquals(NavigationMode.Normal, o.state.navigationMode)
        assertEquals(0, o.state.currentChapterIndex)
        assertEquals(3, o.state.currentSentenceIndex)
        assertEquals(writes, o.repository.writes)
        finish(o.viewModel)
    }

    @Test
    fun lancer_la_narration_en_detour_adopte_la_position_affichee() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 5)))
        advance()

        o.viewModel.onIntent(ReaderIntent.PlayCurrentSentence)
        dispatcher.scheduler.runCurrent()

        assertEquals(NavigationMode.Normal, o.state.navigationMode)
        assertEquals(locator(2, 5), o.committed())
        stopNarration(o.viewModel)
    }

    @Test
    fun ouvrir_une_note_pendant_la_narration_l_arrete_sans_la_relancer() = runTest(dispatcher) {
        val o = openAt(0, 3)
        o.viewModel.onIntent(ReaderIntent.PlayCurrentSentence)
        dispatcher.scheduler.runCurrent()
        awaitRealTime { narrationEngine.requests > 0 }
        assertTrue(o.state.isPlaying)
        val requestsBefore = narrationEngine.requests

        o.viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 5)))
        dispatcher.scheduler.runCurrent()
        Thread.sleep(200)
        dispatcher.scheduler.runCurrent()

        assertFalse(o.state.isPlaying)
        assertEquals("la narration n'est pas relancée sur la note", requestsBefore, narrationEngine.requests)
        assertTrue(o.state.navigationMode is NavigationMode.Detour)
        stopNarration(o.viewModel)
    }

    @Test
    fun fermer_le_livre_en_detour_apres_un_defilement_n_ecrit_rien() = runTest(dispatcher) {
        val o = openAt(0, 3)
        val store = ViewModelStore()
        val viewModel = o.viewModel
        ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
            },
        )[ReaderViewModel::class.java]
        viewModel.onIntent(ReaderIntent.OpenInDetour(locator(2, 2)))
        advance()
        val writes = o.repository.writes

        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(4, pageIndex = 2, detourTargetPageIndex = 1))
        dispatcher.scheduler.advanceTimeBy(50)
        store.clear()
        advance()

        assertEquals(writes, o.repository.writes)
        assertEquals(locator(0, 3), o.committed())
    }

    @Test
    fun la_puce_de_retour_nomme_l_entree_du_sommaire_et_non_le_fichier() {
        val state = ReaderUiState(
            title = "Le Journal d'un homme de trop",
            chapters = listOf(
                ReaderNavigationTestBook.chapter(0).copy(title = "part0010"),
                ReaderNavigationTestBook.chapter(1).copy(title = "part0011"),
            ),
            tableOfContents = listOf(
                com.inktone.domain.model.TableOfContentsEntry("Le 20 mars", chapterIndex = 0),
                com.inktone.domain.model.TableOfContentsEntry("Le 22 mars", chapterIndex = 1),
            ),
            navigationMode = NavigationMode.Detour(returnAnchor = locator(1, 3), target = ViewportPosition(0, 0)),
        )

        assertEquals(UiText.Verbatim("Le 22 mars"), state.detourReturnLabel)
    }
}

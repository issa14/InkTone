package com.inktone.feature.reader

import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.ReadingState
import com.inktone.domain.service.ChapterParser
import com.inktone.feature.reader.ReaderNavigationTestBook.PUBLICATION_ID
import com.inktone.feature.reader.ReaderNavigationTestBook.chapters
import com.inktone.feature.reader.ReaderNavigationTestBook.locator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
 * Entrer dans un chapitre dont le contenu n'est pas encore chargé écrit la position dès son
 * arrivée : sans phrases il n'y a pas de Locator, et le livre se rouvrait dans le chapitre quitté.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelDeferredPositionTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    /** Rend les chapitres du livre ; celui de [gatedIndex] attend [gate]. */
    private class GatedChapterParser(private val gatedIndex: Int, val gate: CompletableDeferred<Unit>) : ChapterParser {
        override fun registerPublication(publicationId: String, fileUri: String, language: com.inktone.domain.valueobject.ContentLanguage) = Unit
        override suspend fun parseChapter(publicationId: String, chapterHref: String, fragment: String?): Chapter {
            val chapter = chapters.first { it.href == chapterHref }
            if (chapter.index == gatedIndex) gate.await()
            return chapter
        }
        override fun preload(publicationId: String, chapterHref: String, scope: CoroutineScope): Job = Job().apply { complete() }
        override fun invalidate(publicationId: String) = Unit
    }

    private fun TestScope.settle(viewModel: ReaderViewModel) {
        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun la_position_s_ecrit_quand_le_chapitre_d_arrivee_est_charge() = runTest(dispatcher) {
        val repository = CountingReadingStateRepository()
        repository.save(ReadingState(PUBLICATION_ID, locator(0, 3), lastReadAt = 1L))
        val shells = chapters.map { if (it.index == 0) it else it.copy(content = ChapterContent.Rich(blocks = emptyList()), sentences = emptyList()) }
        val gate = CompletableDeferred<Unit>()
        val viewModel = ReaderNavigationTestBook.buildViewModel(
            repository, initialChapters = shells, chapterParser = GatedChapterParser(gatedIndex = 1, gate = gate),
        )
        viewModel.onIntent(ReaderIntent.OpenPublication(PUBLICATION_ID))
        dispatcher.scheduler.runCurrent()
        viewModel.cancelCheckpointTimerForTest()
        settle(viewModel)

        viewModel.onIntent(ReaderIntent.NextChapter)
        settle(viewModel)
        assertEquals("rien à écrire tant que le chapitre 1 n'a pas de phrases", locator(0, 3), repository.get(PUBLICATION_ID)!!.locator)

        gate.complete(Unit)
        settle(viewModel)
        assertEquals(locator(1, 0), repository.get(PUBLICATION_ID)!!.locator)
    }
}

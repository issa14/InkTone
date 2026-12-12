package com.inktone.feature.importer

import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakeFileStorageService
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeSearchService
import com.inktone.core.testing.fake.FakeSeriesRecomputeScheduler
import com.inktone.domain.service.ParseResult
import com.inktone.domain.usecase.ImportPublicationUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OpenWithViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val publications = FakePublicationRepository()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun viewModel(parser: FakePublicationParser = FakePublicationParser()): OpenWithViewModel {
        val storage = FakeFileStorageService()
        return OpenWithViewModel(
            ImportPublicationUseCase(parser, publications, storage, FakeSearchService(), FakeChapterParser(), currentParserVersion = 1),
            storage,
            FakeSeriesRecomputeScheduler(),
        )
    }

    @Test
    fun `un fichier nouveau est importe puis ouvert`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onIntent(OpenWithIntent.Open("content://fichiers/Mon livre.epub"))
        val opened = viewModel.bookToOpen.first()

        assertEquals(publications.observeAll().first().single().id, opened)
        assertEquals(OpenWithState.Idle, viewModel.state.value)
    }

    @Test
    fun `un livre deja present s'ouvre sans second import`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onIntent(OpenWithIntent.Open("content://fichiers/Mon livre.epub"))
        val first = viewModel.bookToOpen.first()

        viewModel.onIntent(OpenWithIntent.Open("content://fichiers/Mon livre.epub"))

        assertEquals(first, viewModel.bookToOpen.first())
        assertEquals(1, publications.observeAll().first().size)
    }

    @Test
    fun `un livre protege n'ouvre rien et le dit`() = runTest(dispatcher) {
        val viewModel = viewModel(FakePublicationParser(ParseResult.DrmProtected("DRM")))

        viewModel.onIntent(OpenWithIntent.Open("content://fichiers/Protege.epub"))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.state.value is OpenWithState.Failed)
        assertTrue(publications.observeAll().first().isEmpty())
    }
}

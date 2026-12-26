package com.inktone.feature.settings

import com.inktone.domain.model.VocabularyReview
import com.inktone.domain.model.VocabularyWord
import com.inktone.domain.repository.VocabularyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class VocabularyViewModelTest {

    private class FakeRepository(words: List<VocabularyWord>) : VocabularyRepository {
        val words = MutableStateFlow(words)
        override fun observe() = words
        override suspend fun remember(word: VocabularyWord) = words.update { it + word }
        override suspend fun setReview(headword: String, review: VocabularyReview) =
            words.update { list -> list.map { if (it.headword == headword) it.copy(review = review) else it } }
        override suspend fun delete(headword: String) = words.update { list -> list.filterNot { it.headword == headword } }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `un mot oublie revient dans la seance et reste a reapprendre`() = runTest(UnconfinedTestDispatcher()) {
        val now = Instant.parse("2026-12-26T12:00:00Z")
        val repository = FakeRepository(listOf("phare", "cheval").mapIndexed { index, it -> VocabularyWord(it, "sens", null, null, null, null, lookedUpAt = index.toLong(), review = VocabularyReview(streak = 2)) })
        val viewModel = VocabularyViewModel(repository, Clock.fixed(now, ZoneOffset.UTC))
        backgroundScope.launch { viewModel.state.collect {} }
        assertEquals(2, viewModel.state.value.dueCount)

        viewModel.onIntent(VocabularyIntent.StartReview)
        viewModel.onIntent(VocabularyIntent.Reveal)
        assertTrue(viewModel.state.value.session!!.isRevealed)
        viewModel.onIntent(VocabularyIntent.Answer(remembered = false))
        assertEquals("cheval", viewModel.state.value.session!!.current!!.headword)
        viewModel.onIntent(VocabularyIntent.Answer(remembered = true))
        assertEquals("phare", viewModel.state.value.session!!.current!!.headword)
        viewModel.onIntent(VocabularyIntent.Answer(remembered = true))

        val session = viewModel.state.value.session!!
        assertNull(session.current)
        assertEquals(1, session.rememberedCount)
        assertEquals(0, viewModel.state.value.dueCount)
        assertEquals(mapOf("phare" to 0, "cheval" to 3), repository.words.value.associate { it.headword to it.review.streak })

        viewModel.onIntent(VocabularyIntent.CloseReview)
        assertNull(viewModel.state.value.session)
    }

    @Test
    fun `un mot ne se supprime qu apres confirmation`() = runTest(UnconfinedTestDispatcher()) {
        val repository = FakeRepository(listOf("phare", "cheval").map { VocabularyWord(it, "sens", null, null, null, null, lookedUpAt = 0L) })
        val viewModel = VocabularyViewModel(repository, Clock.systemUTC())
        backgroundScope.launch { viewModel.state.collect {} }

        viewModel.onIntent(VocabularyIntent.RequestDelete("phare"))
        assertEquals("phare", viewModel.state.value.pendingDelete)
        assertEquals(2, repository.words.value.size)

        viewModel.onIntent(VocabularyIntent.CancelDelete)
        viewModel.onIntent(VocabularyIntent.ConfirmDelete)
        assertEquals("annulée, rien ne part", 2, repository.words.value.size)

        viewModel.onIntent(VocabularyIntent.RequestDelete("phare"))
        viewModel.onIntent(VocabularyIntent.ConfirmDelete)
        assertEquals(listOf("cheval"), repository.words.value.map { it.headword })
        assertNull(viewModel.state.value.pendingDelete)
    }
}

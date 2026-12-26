package com.inktone.feature.settings

import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.ui.UiText
import com.inktone.domain.model.DictionaryChoice
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.repository.DictionaryRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DictionariesViewModelTest {

    private class FakeRepository : DictionaryRepository {
        val installed = MutableStateFlow(emptyList<InstalledDictionary>())
        var pending = CompletableDeferred<Result<List<InstalledDictionary>>>()
        var importCount = 0
        override fun observe() = installed
        override suspend fun import(uris: List<String>): Result<List<InstalledDictionary>> {
            importCount++
            return pending.await().onSuccess { installed.value += it }
        }
        override suspend fun delete(id: String) { installed.value = installed.value.filterNot { it.id == id } }
        override suspend fun lookup(forms: List<String>, language: String?): List<DictionaryEntry> = emptyList()
    }

    private val repository = FakeRepository()
    private val preferences = FakePreferencesRepository()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `un import reussi montre le dictionnaire et son nom`() {
        val viewModel = DictionariesViewModel(repository, preferences)
        viewModel.onIntent(DictionariesIntent.Import(listOf("content://a")))
        assertTrue(viewModel.state.value.isImporting)

        val dictionary = InstalledDictionary("1", "Littré", 80_000)
        repository.pending.complete(Result.success(listOf(dictionary)))

        assertFalse(viewModel.state.value.isImporting)
        assertEquals(listOf(dictionary), viewModel.state.value.dictionaries)
        assertEquals(UiText(R.string.dictionaries_added, "Littré"), viewModel.state.value.message)
    }

    @Test
    fun `un import en echec le dit, et un choix annule ne fait rien`() {
        val viewModel = DictionariesViewModel(repository, preferences)
        viewModel.onIntent(DictionariesIntent.Import(emptyList()))
        assertEquals(0, repository.importCount)

        viewModel.onIntent(DictionariesIntent.Import(listOf("content://a")))
        viewModel.onIntent(DictionariesIntent.Import(listOf("content://a")))
        repository.pending.complete(Result.failure(IllegalArgumentException()))

        assertEquals("un second appui pendant l'import est ignoré", 1, repository.importCount)
        assertEquals(UiText(R.string.dictionaries_import_failed), viewModel.state.value.message)
    }

    @Test
    fun `le choix d'une langue ne touche pas l'autre`() {
        val viewModel = DictionariesViewModel(repository, preferences)
        val livio = DictionaryChoice("livio/.Mot", inBook = false)
        viewModel.onIntent(DictionariesIntent.Choose(ContentLanguage.FRENCH, livio))
        viewModel.onIntent(DictionariesIntent.Choose(ContentLanguage.ENGLISH, DictionaryChoice(null, inBook = true)))

        assertEquals(livio, viewModel.state.value.choices[ContentLanguage.FRENCH])
        assertEquals(true, viewModel.state.value.choices[ContentLanguage.ENGLISH]?.inBook)
    }
}

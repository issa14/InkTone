package com.inktone.feature.settings

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.ui.UiText
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.repository.EmptyDictionaryRepository
import com.inktone.domain.service.DictionaryDownload
import com.inktone.domain.service.OnlineDictionaryCatalog
import com.inktone.domain.usecase.InstallOnlineDictionaryUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class DictionaryCatalogTest {

    private class FakeCatalog : OnlineDictionaryCatalog {
        var dictionaries: List<OnlineDictionary>? = null
        val download = CompletableDeferred<DictionaryDownload>()
        val requested = mutableListOf<String>()
        override fun definitions() = listOf(OnlineDictionary("fr", "fr", "fr", 1_000, 10, "https://a", "0"))
        override suspend fun list() = dictionaries
        override suspend fun download(dictionary: OnlineDictionary, onProgress: (Float) -> Unit): DictionaryDownload {
            requested += dictionary.id
            onProgress(0.5f)
            return download.await()
        }
        override suspend fun discard(localUri: String) = Unit
    }

    private val catalog = FakeCatalog()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun dictionary(from: String, to: String) = OnlineDictionary("$from-$to", from, to, 1_000, 10, "https://a", "0")

    private fun entries(query: String = "", books: Set<String> = setOf("en")) = catalogEntries(
        listOf(dictionary("de", "es"), dictionary("fr", "de"), dictionary("de", "fr"), dictionary("en", "fr"), dictionary("en", "de")),
        query, books, appLanguage = "fr",
    ) { Locale(it).getDisplayLanguage(Locale.FRENCH) }.map { it.id }

    @Test
    fun `la langue des livres expliquee dans celle de l'app vient en tete`() {
        assertEquals(listOf("en-fr", "de-fr", "en-de", "fr-de", "de-es"), entries())
    }

    @Test
    fun `la recherche porte sur le nom des langues, sans accent ni ordre`() {
        assertEquals(listOf("de-fr", "fr-de"), entries("francais allem", books = emptySet()))
        assertTrue(entries("grec").isEmpty())
    }

    @Test
    fun `une liste injoignable se redemande, un telechargement coupe se dit sous son dictionnaire`() {
        val viewModel = DictionaryCatalogViewModel(
            catalog, InstallOnlineDictionaryUseCase(catalog, EmptyDictionaryRepository), EmptyDictionaryRepository, FakePublicationRepository(),
        )
        assertTrue(viewModel.state.value.isUnreachable)
        assertEquals("les définitions restent proposées", listOf("fr"), viewModel.state.value.definitions.map { it.id })

        catalog.dictionaries = listOf(dictionary("en", "fr"), dictionary("de", "fr"))
        viewModel.onIntent(DictionaryCatalogIntent.Retry)
        assertFalse(viewModel.state.value.isUnreachable)

        viewModel.onIntent(DictionaryCatalogIntent.Install(dictionary("en", "fr")))
        viewModel.onIntent(DictionaryCatalogIntent.Install(dictionary("de", "fr")))
        assertEquals("un seul téléchargement à la fois", listOf("en-fr"), catalog.requested)
        assertEquals(0.5f, viewModel.state.value.progress)

        catalog.download.complete(DictionaryDownload.Unreachable)
        assertNull(viewModel.state.value.installingId)
        assertEquals("en-fr", viewModel.state.value.failedId)
        assertEquals(UiText(R.string.dictionary_catalog_download_unreachable), viewModel.state.value.message)
    }

    @Test
    fun `la langue d'un livre compte aussi ecrite en trois lettres`() {
        val books = FakePublicationRepository()
        runBlocking {
            books.insert(
                Publication(
                    id = "1", title = "Livre", format = PublicationFormat.EPUB, fileUri = "content://livre", fileHash = "h",
                    fileSize = 100, chapterCount = 1, importDate = 0L, language = "fra",
                ),
            )
        }

        val viewModel = DictionaryCatalogViewModel(catalog, InstallOnlineDictionaryUseCase(catalog, EmptyDictionaryRepository), EmptyDictionaryRepository, books)

        assertEquals(setOf("fr"), viewModel.state.value.bookLanguages)
    }
}

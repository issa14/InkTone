package com.inktone.domain.usecase

import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.DictionaryInstallOutcome
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.service.DictionaryDownload
import com.inktone.domain.service.OnlineDictionaryCatalog
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.assertEquals

class InstallOnlineDictionaryUseCaseTest {

    private var download: DictionaryDownload = DictionaryDownload.Ready("file:/tmp/d")
    private var import = Result.success(emptyList<InstalledDictionary>())
    private val imported = mutableListOf<String>()
    private val discarded = mutableListOf<String>()

    private val useCase = InstallOnlineDictionaryUseCase(
        object : OnlineDictionaryCatalog {
            override fun definitions() = emptyList<OnlineDictionary>()
            override suspend fun list() = emptyList<OnlineDictionary>()
            override suspend fun download(dictionary: OnlineDictionary, onProgress: (Float) -> Unit) = download
            override suspend fun discard(localUri: String) { discarded += localUri }
        },
        object : DictionaryRepository {
            override fun observe() = flowOf(emptyList<InstalledDictionary>())
            override suspend fun import(uris: List<String>) = import.also { imported += uris }
            override suspend fun delete(id: String) = Unit
            override suspend fun lookup(forms: List<String>, language: String?) = emptyList<DictionaryEntry>()
        },
    )
    private val dictionary = OnlineDictionary("fra-spa", "fr", "es", 1, 1, "https://a", "0")

    @Test
    fun `le fichier telecharge est installe puis efface, meme si l'installation echoue`() = runTest {
        assertEquals(DictionaryInstallOutcome.Installed, useCase(dictionary) {})
        import = Result.failure(IllegalArgumentException())
        assertEquals(DictionaryInstallOutcome.Failed, useCase(dictionary) {})

        assertEquals(2, imported.size)
        assertEquals(imported, discarded)
    }

    @Test
    fun `sans fichier valide, rien n'est installe`() = runTest {
        download = DictionaryDownload.Unreachable
        assertEquals(DictionaryInstallOutcome.Unreachable, useCase(dictionary) {})
        download = DictionaryDownload.Corrupt
        assertEquals(DictionaryInstallOutcome.Failed, useCase(dictionary) {})

        assertEquals(emptyList<String>(), imported)
    }
}

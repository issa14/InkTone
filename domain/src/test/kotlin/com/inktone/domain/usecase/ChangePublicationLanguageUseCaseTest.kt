package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ChangePublicationLanguageUseCaseTest {

    private val publication = Publication(
        id = "pub-1", title = "Great Expectations", language = null, format = PublicationFormat.EPUB,
        fileUri = "content://fake/1", fileHash = "hash1", fileSize = 1000L,
        chapterCount = 10, importDate = 0L,
        locatorAnchorVersion = 13, searchIndexVersion = 1, refreshFailedFor = "parser=13;index=1",
    )

    private val repository = FakePublicationRepository()
    private val preAnalysisStore = FakePreAnalysisStore()
    private val useCase = ChangePublicationLanguageUseCase(repository, preAnalysisStore, FakeChapterParser())

    @Test
    fun `la langue choisie remplace la langue declaree`() = runTest {
        repository.insert(publication)

        useCase(publication.id, ContentLanguage.ENGLISH)

        val changed = repository.getById(publication.id)!!
        assertEquals("en", changed.language)
        assertEquals(ContentLanguage.ENGLISH, changed.contentLanguage)
    }

    @Test
    fun `l'analyse du livre est jetee et sa reindexation demandee`() = runTest {
        repository.insert(publication)

        useCase(publication.id, ContentLanguage.ENGLISH)

        val changed = repository.getById(publication.id)!!
        assertEquals(listOf(publication.id), preAnalysisStore.deleted)
        assertEquals(0, changed.searchIndexVersion)
        assertEquals(0, changed.locatorAnchorVersion)
        assertNull(changed.refreshFailedFor)
    }

    @Test
    fun `une langue non prise en charge est refusee`() = runTest {
        repository.insert(publication)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { useCase(publication.id, ContentLanguage("de")) }
        }
    }
}

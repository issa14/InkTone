package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ChangePublicationLanguageUseCaseTest {

    private val publication = Publication(
        id = "pub-1", title = "Great Expectations", language = null, format = PublicationFormat.EPUB,
        fileUri = "content://fake/1", fileHash = "hash1", fileSize = 1000L,
        chapterCount = 10, importDate = 0L,
    )

    @Test
    fun `la langue choisie remplace la langue declaree`() = runTest {
        val repository = FakePublicationRepository().apply { insert(publication) }

        ChangePublicationLanguageUseCase(repository)(publication.id, ContentLanguage.ENGLISH)

        val changed = repository.getById(publication.id)!!
        assertEquals("en", changed.language)
        assertEquals(ContentLanguage.ENGLISH, changed.contentLanguage)
    }

    @Test
    fun `une langue non prise en charge est refusee`() = runTest {
        val repository = FakePublicationRepository().apply { insert(publication) }

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                ChangePublicationLanguageUseCase(repository)(publication.id, ContentLanguage("de"))
            }
        }
    }
}

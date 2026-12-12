package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePublicationMetadataUseCaseTest {

    private val publication = Publication(
        id = "pub-1", title = "Great Expectations", authors = listOf("Charles Dickens"),
        format = PublicationFormat.EPUB, fileUri = "content://fake/1", fileHash = "hash1",
        fileSize = 1000L, chapterCount = 10, importDate = 0L,
    )

    private val repository = FakePublicationRepository()
    private val useCase = UpdatePublicationMetadataUseCase(repository)

    @Test
    fun `corrige le titre et normalise les auteurs`() = runTest {
        repository.insert(publication)

        useCase("pub-1", "  De grandes espérances  ", listOf(" Dickens, Charles ", "", "  "))

        val changed = repository.getById("pub-1")!!
        assertEquals("De grandes espérances", changed.title)
        assertEquals(listOf("Dickens, Charles"), changed.authors)
        assertTrue(changed.metadataUpdatedAt!! > 0L)
    }

    @Test
    fun `un titre blanc est refuse`() = runTest {
        repository.insert(publication)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { useCase("pub-1", "   ", emptyList()) }
        }
    }
}

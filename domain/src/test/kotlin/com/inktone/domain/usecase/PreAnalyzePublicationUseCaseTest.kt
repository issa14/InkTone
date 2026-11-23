package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePreAnalysisBuilder
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.ParseResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pré-analyse construite à la première ouverture d'un livre (cache plafonné, lot Stockage allégé). */
class PreAnalyzePublicationUseCaseTest {

    private val repository = FakePublicationRepository()
    private val store = FakePreAnalysisStore()
    private val builder = FakePreAnalysisBuilder()

    private fun publication(format: PublicationFormat = PublicationFormat.EPUB) = Publication(
        id = "pub", title = "Livre", format = format, fileUri = "content://fake/pub",
        fileHash = "hash", fileSize = 10L, chapterCount = 2, importDate = 0L,
    )

    private val parser = FakePublicationParser(
        result = ParseResult.Success(
            documentModel = DocumentModel(
                chapters = listOf("cover.xhtml", "ch1.xhtml").map {
                    Chapter(index = 0, href = it, title = null, content = ChapterContent.Rich(emptyList()))
                },
                tableOfContents = emptyList(),
                resources = emptyList(),
            ),
            isDrmProtected = false,
        ),
    )

    private fun useCase() = PreAnalyzePublicationUseCase(repository, parser, builder, store)

    @Test
    fun `construit la pre-analyse du livre puis ramene le cache sous son plafond`() = runTest {
        repository.insert(publication())

        assertTrue(useCase()("pub"))

        assertEquals(listOf("cover.xhtml", "ch1.xhtml"), store.savedChapters("pub")?.map { it.href })
        assertTrue(store.isFresh("pub", "hash"))
        assertEquals(listOf("pub"), builder.rewrittenPublicationIds)
        assertEquals(1, store.trimCount)
    }

    @Test
    fun `une pre-analyse a jour n'est pas refaite`() = runTest {
        repository.insert(publication())
        store.save("pub", "hash", emptyList())

        assertTrue(useCase()("pub"))

        assertTrue(builder.analyzedFileUris.isEmpty())
    }

    @Test
    fun `seul l'EPUB a une pre-analyse`() = runTest {
        repository.insert(publication(PublicationFormat.PDF))

        assertFalse(useCase()("pub"))
        assertFalse(store.exists("pub"))
    }
}

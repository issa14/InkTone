package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePreAnalysisBuilder
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.ChapterHeading
import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.TableOfContentsEntry
import com.inktone.domain.service.ParseResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rattrapage du sommaire des livres importés avant MIGRATION_44_45. */
class BackfillChapterHeadingsUseCaseTest {

    private val repository = FakePublicationRepository()

    private fun publication(id: String, format: PublicationFormat = PublicationFormat.EPUB, headings: ChapterHeadings? = null) =
        Publication(
            id = id, title = "Titre $id", format = format, fileUri = "content://fake/$id", fileHash = "hash-$id",
            fileSize = 100L, chapterCount = 2, importDate = 0L, chapterHeadings = headings,
        )

    private fun shell(href: String) = Chapter(index = 0, href = href, title = null, content = ChapterContent.Rich(emptyList()))

    private fun parser(toc: List<TableOfContentsEntry>) = FakePublicationParser(
        result = ParseResult.Success(
            documentModel = DocumentModel(listOf(shell("a.xhtml"), shell("b.xhtml")), toc, emptyList()),
            isDrmProtected = false,
        ),
    )

    private suspend fun headingsOf(id: String) = repository.observeAll().first().single { it.id == id }.chapterHeadings

    @Test
    fun `un sommaire sans ancre est enregistre sans analyser le livre`() = runTest {
        repository.insert(publication("p1"))
        val builder = FakePreAnalysisBuilder()

        val outcome = BackfillChapterHeadingsUseCase(repository, parser(listOf(TableOfContentsEntry("Le phare", 1))), builder)()

        assertEquals(BackfillChapterHeadingsUseCase.Outcome(filled = 1, failed = 0), outcome)
        assertEquals(ChapterHeadings(listOf(ChapterHeading(1, 0, "Le phare"))), headingsOf("p1"))
        assertTrue(builder.analyzedFileUris.isEmpty())
    }

    @Test
    fun `un sommaire qui vise des ancres fait analyser le livre pour les situer`() = runTest {
        repository.insert(publication("p1"))
        val builder = FakePreAnalysisBuilder(anchorsByHref = mapOf("b.xhtml" to mapOf("c2" to 900)))
        val toc = listOf(TableOfContentsEntry("Un", 1), TableOfContentsEntry("Deux", 1, fragment = "c2"))

        BackfillChapterHeadingsUseCase(repository, parser(toc), builder)()

        assertEquals(ChapterHeadings(listOf(ChapterHeading(1, 0, "Un"), ChapterHeading(1, 900, "Deux"))), headingsOf("p1"))
    }

    @Test
    fun `seuls les EPUB sans sommaire sont traites`() = runTest {
        val existing = ChapterHeadings(listOf(ChapterHeading(0, 0, "Déjà là")))
        repository.insert(publication("deja", headings = existing))
        repository.insert(publication("txt", format = PublicationFormat.TXT))

        val outcome = BackfillChapterHeadingsUseCase(repository, parser(listOf(TableOfContentsEntry("X", 0))), FakePreAnalysisBuilder())()

        assertEquals(0, outcome.filled)
        assertEquals(existing, headingsOf("deja"))
        assertEquals(null, headingsOf("txt"))
    }

    @Test
    fun `un livre illisible est compte sans bloquer les suivants`() = runTest {
        repository.insert(publication("illisible"))
        repository.insert(publication("ok"))
        val toc = listOf(TableOfContentsEntry("Un", 1, fragment = "x"))

        val outcome = BackfillChapterHeadingsUseCase(
            repository, parser(toc), FakePreAnalysisBuilder(failingFileUris = setOf("content://fake/illisible")),
        )()

        assertEquals(BackfillChapterHeadingsUseCase.Outcome(filled = 1, failed = 1), outcome)
        assertEquals(ChapterHeadings(listOf(ChapterHeading(1, 0, "Un"))), headingsOf("ok"))
    }
}

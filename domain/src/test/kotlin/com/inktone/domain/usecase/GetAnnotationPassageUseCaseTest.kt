package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.Sentence
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GetAnnotationPassageUseCaseTest {

    private val publication = Publication(
        id = "pub", title = "Le Rivage des Syrtes", authors = listOf("Julien Gracq"),
        format = PublicationFormat.EPUB, fileUri = "content://fake/pub", fileHash = "h", fileSize = 1L, chapterCount = 1, importDate = 0L,
    )
    private val longSentence = "Mot ".repeat(100).trim() + "."
    private val chapter = Chapter(
        index = 0, href = "ch1.xhtml", title = null, content = ChapterContent.Rich(emptyList()),
        sentences = listOf(
            Sentence(0, "Premier paragraphe.", startOffset = 0, endOffset = 19, blockIndex = 0),
            Sentence(1, longSentence, startOffset = 20, endOffset = 20 + longSentence.length, blockIndex = 1),
        ),
    )

    private fun locator(offset: Int, href: String = "ch1.xhtml") = Locator(resourceHref = href, chapterIndex = 0, charOffset = offset)

    private suspend fun useCase(parser: FakeChapterParser = FakeChapterParser(chaptersByHref = mapOf("ch1.xhtml" to chapter))) =
        GetAnnotationPassageUseCase(FakePublicationRepository().apply { insert(publication) }, parser)

    @Test
    fun relit_le_passage_entier_au_dela_de_l_extrait_stocke() = runTest {
        val end = 20 + longSentence.length
        val passage = useCase()("pub", locator(0), locator(end), storedExcerpt = "Premier paragraphe. Mot Mot…")!!

        assertEquals("Premier paragraphe.\n$longSentence", passage.text)
        assertTrue(passage.isComplete)
        assertEquals("Le Rivage des Syrtes", passage.bookTitle)
        assertEquals(listOf("Julien Gracq"), passage.authors)
    }

    @Test
    fun retombe_sur_l_extrait_quand_le_chapitre_ne_se_relit_pas() = runTest {
        val passage = useCase(FakeChapterParser(failingHrefs = setOf("ch1.xhtml")))(
            "pub", locator(0), locator(19), storedExcerpt = "Premier paragraphe.",
        )!!

        assertEquals("Premier paragraphe.", passage.text)
        assertFalse(passage.isComplete)
        assertEquals("Le Rivage des Syrtes", passage.bookTitle)
    }

    @Test
    fun livre_supprime_rend_l_extrait_sans_livre() = runTest {
        val passage = useCase()("absent", locator(0), locator(19), storedExcerpt = "Premier paragraphe.")!!

        assertFalse(passage.isComplete)
        assertNull(passage.bookTitle)
        assertEquals(emptyList<String>(), passage.authors)
    }

    @Test
    fun rien_a_rendre_sans_relecture_ni_extrait() = runTest {
        assertNull(useCase()("pub", locator(0), locator(19, href = "ch2.xhtml"), storedExcerpt = null))
    }
}

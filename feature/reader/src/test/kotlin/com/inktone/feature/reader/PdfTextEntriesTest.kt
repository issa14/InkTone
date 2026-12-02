package com.inktone.feature.reader

import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.StyledText
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfTextEntriesTest {

    private fun page(index: Int, vararg texts: String) = Chapter(
        index = index, href = "page-$index", title = null,
        content = ChapterContent.Rich(texts.map { BookBlock.ParagraphBlock(StyledText.plain(it), 0 until it.length) }),
    )

    @Test
    fun `chaque page suit son repere, une page non lue attend, une image est signalee`() {
        val entries = pdfTextEntries(
            listOf(page(0, "Un.", "Deux."), page(1), page(2), page(3, "Trois.")),
            textlessPages = setOf(2),
        )
        assertEquals(
            listOf("p0-b0", "p0-b1", "p1", "p1-pending", "p2", "p2-textless", "p3", "p3-b0"),
            entries.map { it.key },
        )
    }

    @Test
    fun `les cles sont uniques`() {
        val entries = pdfTextEntries(List(50) { page(it, "a", "b") }, emptySet())
        assertEquals(entries.size, entries.map { it.key }.toSet().size)
    }
}

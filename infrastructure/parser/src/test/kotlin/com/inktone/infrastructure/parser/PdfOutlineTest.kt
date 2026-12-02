package com.inktone.infrastructure.parser

import com.inktone.domain.model.TableOfContentsEntry
import io.legere.pdfiumandroid.PdfDocument
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfOutlineTest {

    private fun bookmark(title: String?, page: Long, vararg children: PdfDocument.Bookmark) = PdfDocument.Bookmark().apply {
        this.title = title
        pageIdx = page
        @Suppress("UNCHECKED_CAST")
        (this.children as MutableList<PdfDocument.Bookmark>).addAll(children)
    }

    @Test
    fun `le sommaire garde sa hierarchie, une page par entree`() {
        val outline = listOf(bookmark("Partie I", 4, bookmark("Chapitre 1", 5), bookmark("Chapitre 2", 12)), bookmark("Notes", 40))
        assertEquals(
            listOf(
                TableOfContentsEntry("Partie I", 4, listOf(TableOfContentsEntry("Chapitre 1", 5), TableOfContentsEntry("Chapitre 2", 12))),
                TableOfContentsEntry("Notes", 40),
            ),
            outline.toEntries(pageCount = 50, depth = 0),
        )
    }

    @Test
    fun `une entree sans titre ou hors du document laisse sa place a ses sous-entrees`() {
        val outline = listOf(bookmark("  ", 3, bookmark("Préface", 3)), bookmark("Annexe", 99), bookmark(" Fin ", 9))
        assertEquals(
            listOf(TableOfContentsEntry("Préface", 3), TableOfContentsEntry("Fin", 9)),
            outline.toEntries(pageCount = 10, depth = 0),
        )
    }
}

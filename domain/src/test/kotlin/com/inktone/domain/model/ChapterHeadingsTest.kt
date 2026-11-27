package com.inktone.domain.model

import com.inktone.domain.valueobject.Locator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterHeadingsTest {

    private fun chapter(index: Int, anchors: Map<String, Int> = emptyMap()) =
        Chapter(index = index, href = "ch$index.xhtml", title = null, content = ChapterContent.Rich(emptyList()), anchors = anchors)

    private fun at(chapterIndex: Int, charOffset: Int) =
        Locator(resourceHref = "ch$chapterIndex.xhtml", chapterIndex = chapterIndex, charOffset = charOffset)

    @Test
    fun `une position prend le titre de la derniere entree qui la precede`() {
        val headings = ChapterHeadings.of(
            listOf(TableOfContentsEntry("Le départ", 1), TableOfContentsEntry("Le phare", 3)),
            (0..4).map { chapter(it) },
        )

        assertEquals("Le départ", headings.titleAt(at(1, 0)))
        assertEquals("Le départ", headings.titleAt(at(2, 500)))
        assertEquals("Le phare", headings.titleAt(at(4, 10)))
    }

    @Test
    fun `avant la premiere entree il n'y a pas de titre`() {
        val headings = ChapterHeadings.of(listOf(TableOfContentsEntry("Chapitre 1", 2)), (0..3).map { chapter(it) })

        assertNull(headings.titleAt(at(0, 0)))
        assertNull(headings.titleAt(at(1, 99)))
    }

    @Test
    fun `plusieurs chapitres dans un fichier se distinguent par leurs ancres`() {
        val headings = ChapterHeadings.of(
            listOf(
                TableOfContentsEntry("Chapitre 47", 5, fragment = "c47"),
                TableOfContentsEntry("Chapitre 48", 5, fragment = "c48"),
            ),
            (0..4).map { chapter(it) } + chapter(5, anchors = mapOf("c47" to 0, "c48" to 12_000)),
        )

        assertEquals("Chapitre 47", headings.titleAt(at(5, 11_999)))
        assertEquals("Chapitre 48", headings.titleAt(at(5, 12_000)))
    }

    @Test
    fun `a position egale l'entree la plus profonde l'emporte`() {
        val headings = ChapterHeadings.of(
            listOf(TableOfContentsEntry("Première partie", 1, children = listOf(TableOfContentsEntry("Chapitre 1", 1)))),
            (0..1).map { chapter(it) },
        )

        assertEquals("Chapitre 1", headings.titleAt(at(1, 0)))
    }

    @Test
    fun `une ancre introuvable ramene l'entree au debut de son chapitre et les titres vides sont ignores`() {
        val headings = ChapterHeadings.of(
            listOf(TableOfContentsEntry("  ", 0), TableOfContentsEntry("- Épilogue", 2, fragment = "absente")),
            (0..2).map { chapter(it) },
        )

        assertEquals(listOf(ChapterHeading(2, 0, "Épilogue")), headings.entries)
    }
}

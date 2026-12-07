package com.inktone.feature.reader

import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.TableOfContentsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayedTableOfContentsTest {

    // Le libellé de repli vient des ressources à l'écran ; ici, celui du français.
    private val fallback: (Int) -> String = { "Chapitre ${it + 1}" }

    private fun chapter(index: Int, title: String? = null) =
        Chapter(index = index, href = "c$index.xhtml", title = title, content = ChapterContent.Rich(emptyList()))

    @Test
    fun `le sommaire du livre est garde tel quel`() {
        val toc = listOf(TableOfContentsEntry("Prologue", chapterIndex = 0))
        assertEquals(toc, displayedTableOfContents(toc, listOf(chapter(0), chapter(1)), isFixedPage = false, chapterFallbackTitle = fallback))
    }

    @Test
    fun `sans sommaire, chaque fichier devient une entree libellee comme la ligne de statut`() {
        val entries = displayedTableOfContents(emptyList(), listOf(chapter(0), chapter(1, "Épilogue"), chapter(2, " ")), isFixedPage = false, chapterFallbackTitle = fallback)
        assertEquals(
            listOf(
                TableOfContentsEntry("Chapitre 1", chapterIndex = 0),
                TableOfContentsEntry("Épilogue", chapterIndex = 1),
                TableOfContentsEntry("Chapitre 3", chapterIndex = 2),
            ),
            entries,
        )
    }

    @Test
    fun `un fichier titre comme le livre garde son numero`() {
        val entries = displayedTableOfContents(
            emptyList(), listOf(chapter(0), chapter(1, "La nuit des temps")), isFixedPage = false, bookTitle = "La Nuit des temps",
            chapterFallbackTitle = fallback,
        )
        assertEquals(TableOfContentsEntry("Chapitre 2", chapterIndex = 1), entries[1])
    }

    @Test
    fun `un pdf sans plan n'en recoit pas un page par page`() {
        assertTrue(displayedTableOfContents(emptyList(), listOf(chapter(0), chapter(1)), isFixedPage = true, chapterFallbackTitle = fallback).isEmpty())
    }
}

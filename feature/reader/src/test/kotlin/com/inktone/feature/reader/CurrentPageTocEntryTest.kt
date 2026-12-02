package com.inktone.feature.reader

import com.inktone.domain.model.TableOfContentsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurrentPageTocEntryTest {

    // Aplati : Partie I (4), Chapitre 1 (5), Chapitre 2 (12), Notes (40).
    private val entries = listOf(
        TableOfContentsEntry("Partie I", 4),
        TableOfContentsEntry("Chapitre 1", 5),
        TableOfContentsEntry("Chapitre 2", 12),
        TableOfContentsEntry("Notes", 40),
    )

    @Test
    fun `une section couvre ses pages jusqu'a la suivante`() {
        assertEquals(1, currentPageTocEntryIndex(entries, 5))
        assertEquals(1, currentPageTocEntryIndex(entries, 11))
        assertEquals(2, currentPageTocEntryIndex(entries, 12))
        assertEquals(3, currentPageTocEntryIndex(entries, 300))
    }

    @Test
    fun `avant la premiere entree il n'y a pas de section en cours`() {
        assertNull(currentPageTocEntryIndex(entries, 2))
    }

    @Test
    fun `deux entrees sur la meme page, la derniere l'emporte`() {
        val samePage = listOf(TableOfContentsEntry("Partie II", 20), TableOfContentsEntry("Chapitre 5", 20))
        assertEquals(1, currentPageTocEntryIndex(samePage, 21))
    }
}

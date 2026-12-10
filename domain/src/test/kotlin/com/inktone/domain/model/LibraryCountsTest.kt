package com.inktone.domain.model

import com.inktone.domain.valueobject.Locator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryCountsTest {

    private fun book(id: String, isFavorite: Boolean = false) = Publication(
        id = id, title = id, format = PublicationFormat.TXT, fileUri = "content://$id", fileHash = id, fileSize = 1,
        chapterCount = 1, chapterLengths = ChapterLengths(listOf(10_000)), importDate = 0L, isFavorite = isFavorite,
    )

    private fun stateAt(id: String, charOffset: Int) =
        ReadingState(publicationId = id, locator = Locator("txt", chapterIndex = 0, charOffset = charOffset), lastReadAt = 0L)

    @Test
    fun chaque_livre_compte_dans_un_seul_statut_comme_dans_les_filtres() {
        val publications = listOf(book("neuf"), book("entame", isFavorite = true), book("fini"), book("neuf2", isFavorite = true))
        val states = listOf(stateAt("entame", 100), stateAt("fini", 9_900))

        val counts = LibraryCounts.of(publications, states)

        assertEquals(LibraryCounts(total = 4, inProgress = 1, unread = 2, finished = 1, favorites = 2), counts)
    }

    @Test
    fun une_position_ouverte_au_tout_debut_fait_un_livre_en_cours_pas_un_non_lu() {
        val counts = LibraryCounts.of(listOf(book("a")), listOf(stateAt("a", 0)))

        assertEquals(1, counts.inProgress)
        assertEquals(0, counts.unread)
    }

    @Test
    fun un_livre_marque_comme_lu_sans_position_est_compte_comme_termine() {
        val markedRead = book("a").copy(finishedAt = 123L)

        val counts = LibraryCounts.of(listOf(markedRead), emptyList())

        assertEquals(0, counts.unread)
        assertEquals(1, counts.finished)
    }

    @Test
    fun une_position_sans_livre_ne_compte_pas() {
        val counts = LibraryCounts.of(listOf(book("a")), listOf(stateAt("supprime", 9_900)))

        assertEquals(LibraryCounts(total = 1, inProgress = 0, unread = 1, finished = 0, favorites = 0), counts)
    }

    @Test
    fun les_filtres_qui_ouvrent_une_liste_n_ont_pas_de_compte() {
        val counts = LibraryCounts.of(listOf(book("a")), emptyList())

        assertEquals(1, counts.of(FilterMode.ALL))
        assertEquals(1, counts.of(FilterMode.UNREAD))
        assertNull(counts.of(FilterMode.SERIES))
        assertNull(counts.of(FilterMode.GENRE))
    }

    @Test(expected = IllegalArgumentException::class)
    fun des_statuts_qui_ne_font_pas_le_total_sont_refuses() {
        LibraryCounts(total = 3, inProgress = 1, unread = 1, finished = 0, favorites = 0)
    }
}

package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TagTest {

    private fun book(id: String, vararg tags: String, importDate: Long = 0L) = Publication(
        id = id, title = "Livre $id", format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1L, chapterCount = 1, importDate = importDate, tags = tags.toList(),
    )

    @Test
    fun un_nom_saisi_est_nettoye_et_borne() {
        assertEquals("Club de lecture", Tags.clean("  Club   de\tlecture "))
        assertNull(Tags.clean("   "))
        assertEquals(Tags.MAX_LENGTH, Tags.clean("x".repeat(100))!!.length)
    }

    @Test
    fun casse_accents_et_espaces_ne_separent_pas_une_etiquette() {
        assertEquals(listOf("À lire"), Tags.normalize(listOf("À lire", "a LIRE", " à  lire ", "")))
        assertTrue(book("1", "Été 2026").hasTag("ete 2026"))
    }

    @Test
    fun un_livre_refuse_des_etiquettes_en_double_ou_vides() {
        assertThrows(IllegalArgumentException::class.java) { book("1", "SF", "sf") }
        assertThrows(IllegalArgumentException::class.java) { book("1", " ") }
    }

    @Test
    fun poser_une_etiquette_deja_presente_ne_change_rien() {
        val tags = listOf("SF")
        assertEquals(tags, tags.withTag("sf"))
        assertEquals(listOf("SF", "Prêté"), tags.withTag(" Prêté "))
        assertEquals(emptyList<String>(), tags.withoutTag("Sf"))
    }

    @Test
    fun renommer_vers_une_etiquette_existante_les_fusionne_a_sa_place() {
        assertEquals(listOf("Science-fiction", "Prêté"), listOf("SF", "Prêté", "Science-fiction").withTagRenamed("sf", "Science-fiction"))
        assertEquals(listOf("SF"), listOf("sf").withTagRenamed("sf", "SF"))
        assertEquals(listOf("Prêté"), listOf("Prêté").withTagRenamed("SF", "Autre"))
    }

    @Test
    fun les_etiquettes_de_la_bibliotheque_comptent_leurs_livres_sous_la_premiere_graphie() {
        val summaries = tagSummaries(
            listOf(
                book("récent", "club", importDate = 2),
                book("ancien", "Club", "Prêté", importDate = 1),
                book("sans"),
            ),
        )
        assertEquals(listOf(TagSummary("Club", 2), TagSummary("Prêté", 1)), summaries)
    }

    @Test
    fun la_couverture_d_une_etiquette_dit_si_toute_la_selection_la_porte() {
        val books = listOf(book("1", "Club"), book("2"))
        assertEquals(TagCoverage.SOME, tagCoverage("club", books))
        assertEquals(TagCoverage.ALL, tagCoverage("club", books.take(1)))
        assertEquals(TagCoverage.NONE, tagCoverage("Prêté", books))
        assertEquals(TagCoverage.NONE, tagCoverage("Club", emptyList()))
    }
}

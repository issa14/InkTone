package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterOpeningTest {

    private val long = "x".repeat(5_000)
    private fun chapter(heading: String?, text: String = long) =
        ChapterOpening(heading, text.take(80), text.length)
    private fun announcement(text: String) = ChapterOpening(null, text, text.length)

    /** Zombie Story : sommaire de trois renvois de notes vers le dernier fichier. */
    private val notesOnly = (1..3).map { TableOfContentsEntry("$it", chapterIndex = 13) }

    private fun TableOfContentsEntry.titles(): List<String> = listOf(title) + children.flatMap { it.titles() }

    @Test
    fun un_livre_en_parties_aux_chapitres_numerotes_retrouve_ses_parties_et_ses_chapitres() {
        val openings = listOf(
            ChapterOpening.EMPTY,
            chapter(null, "David Wellington a grandi en Pennsylvanie. Par la suite il"),
            announcement("Première partie"),
            chapter("1."), chapter("2."), chapter("3."), chapter("4."),
            announcement("TR OISIÈME PA RTIE"),
            chapter("1."), chapter("13"), chapter("3."), chapter("4."),
            chapter(null, "BRAGELONNE – MILADY, C'EST AUSSI LE CLUB"),
            chapter(null, "Center Disease Control"),
        )

        val toc = replacementTableOfContents(notesOnly, openings, bookTitle = "Zombie Island")!!

        assertEquals(
            listOf("David Wellington a grandi en…", "Première partie", "Troisième partie", "BRAGELONNE – MILADY, C'EST AUSSI LE CLUB", "Center Disease Control"),
            toc.map { it.title },
        )
        assertEquals(listOf(1, 2, 7, 12, 13), toc.map { it.chapterIndex })
        assertEquals(listOf("Chapitre 1", "Chapitre 2", "Chapitre 3", "Chapitre 4"), toc[1].children.map { it.title })
        assertEquals(listOf(3, 4, 5, 6), toc[1].children.map { it.chapterIndex })
        assertEquals(listOf("Chapitre 1", "Chapitre 13", "Chapitre 3", "Chapitre 4"), toc[2].children.map { it.title })
    }

    @Test
    fun un_sommaire_qui_guide_est_garde() {
        val openings = List(10) { chapter("$it.") }
        val toc = (0 until 10).map { TableOfContentsEntry("Chapitre $it", it) }
        assertNull(replacementTableOfContents(toc, openings, bookTitle = null))
    }

    @Test
    fun un_livre_court_garde_son_sommaire() {
        val openings = List(5) { chapter("$it.") }
        assertNull(replacementTableOfContents(notesOnly, openings, bookTitle = null))
    }

    @Test
    fun des_fichiers_presque_vides_ne_suffisent_pas_a_remplacer_le_sommaire() {
        val openings = List(10) { chapter("$it.", "Texte court") }
        assertNull(replacementTableOfContents(notesOnly, openings, bookTitle = null))
    }

    @Test
    fun un_sommaire_vide_est_remplace_par_les_titres_des_fichiers() {
        val openings = List(9) { chapter(if (it == 0) "Le grand départ" else "Chapitre $it") }
        val toc = replacementTableOfContents(emptyList(), openings, bookTitle = null)!!
        assertEquals("Le grand départ", toc.first().title)
        assertTrue(toc.all { it.children.isEmpty() })
    }

    @Test
    fun un_titre_qui_n_est_que_celui_du_livre_cede_au_debut_du_texte() {
        val openings = List(9) { chapter("La nuit des temps", "Il faisait nuit sur la base $it. $long") }
        val toc = replacementTableOfContents(emptyList(), openings, bookTitle = "La nuit des temps")!!
        assertEquals("Il faisait nuit sur la base 0…", toc.first().title)
    }

    @Test
    fun les_annonces_de_partie_courantes_sont_reconnues() {
        listOf(
            "Deuxième partie" to "Deuxième partie",
            "LIVRE II" to "Livre ii",
            "Livre premier" to "Livre premier",
            "Partie 3" to "Partie 3",
        ).forEach { (text, expected) ->
            val openings = listOf(announcement(text)) + List(8) { chapter("${it + 1}.") }
            val toc = replacementTableOfContents(emptyList(), openings, bookTitle = null)!!
            assertEquals(text, expected, toc.single().title)
        }
    }

    @Test
    fun un_texte_court_qui_n_annonce_pas_de_partie_reste_une_entree() {
        val openings = listOf(announcement("Le départ"), announcement("Contacte-moi")) + List(8) { chapter("${it + 1}.") }
        val toc = replacementTableOfContents(emptyList(), openings, bookTitle = null)!!
        assertEquals(listOf("Le départ", "Contacte-moi"), toc.take(2).map { it.title })
        assertTrue(toc.all { it.children.isEmpty() })
    }

    @Test
    fun un_sommaire_d_au_moins_huit_entrees_est_garde_meme_vers_un_seul_fichier() {
        val toc = (1..8).map { TableOfContentsEntry("Titre $it", 0, fragment = "p$it") }
        assertNull(replacementTableOfContents(toc, List(10) { chapter("$it.") }, bookTitle = null))
    }

    @Test
    fun un_numero_en_tete_du_texte_titre_le_chapitre() {
        val openings = listOf(
            chapter(null, "1 Noire était la mer sur laquelle $long"),
            chapter(null, "2. BARTIméUS Quand je me pose $long"),
            chapter(null, "15 heures sonnaient quand $long"),
        ) + List(6) { chapter("Suite") }
        val toc = replacementTableOfContents(emptyList(), openings, bookTitle = null)!!
        assertEquals(listOf("Chapitre 1", "Chapitre 2", "15 heures sonnaient quand…"), toc.take(3).map { it.title })
    }

    @Test
    fun les_reperes_lus_hors_du_sommaire_situent_un_chapitre_numerote_par_sa_partie() {
        val toc = listOf(
            TableOfContentsEntry("Deuxième partie", 2, listOf(TableOfContentsEntry("Chapitre 1", 3), TableOfContentsEntry("Le retour", 4))),
            TableOfContentsEntry("Notes", 5),
        ).withSituatedTitles()
        assertEquals(listOf("Deuxième partie", "Notes"), toc.map { it.title })
        assertEquals(listOf("Deuxième partie · Chapitre 1", "Le retour"), toc[0].children.map { it.title })
    }
}

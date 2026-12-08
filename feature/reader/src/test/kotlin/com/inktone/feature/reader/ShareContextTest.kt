package com.inktone.feature.reader

import com.inktone.domain.model.TableOfContentsEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Lot 21, tâche 7 (correctif) — `buildShareContext` était auparavant
 * écrite en ligne dans `ReaderScreen`, donc invérifiable sans
 * instrumentation. Le repère de repli (« Page N » sur un PDF) vient de
 * `positionText`, couvert dans `LocalizedFormatsTest`.
 */
class ShareContextTest {

    @Test
    fun titre_auteur_et_chapitre_sont_joints_dans_l_ordre() {
        assertEquals(
            "Les Misérables — Victor Hugo — Fantine",
            buildShareContext(
                title = "Les Misérables",
                author = "Victor Hugo",
                chapterTitle = "Fantine",
                positionLabel = "Chapitre 1",
            ),
        )
    }

    @Test
    fun sans_titre_de_chapitre_le_repere_de_position_le_remplace() {
        assertEquals(
            "Page 3",
            buildShareContext(title = null, author = null, chapterTitle = null, positionLabel = "Page 3"),
        )
        assertEquals(
            "Page 3",
            buildShareContext(title = null, author = null, chapterTitle = " ", positionLabel = "Page 3"),
        )
    }

    @Test
    fun titre_et_auteur_blancs_sont_ignores() {
        assertEquals(
            "Chapitre 1",
            buildShareContext(title = "  ", author = "", chapterTitle = null, positionLabel = "Chapitre 1"),
        )
    }

    @Test
    fun le_contexte_n_est_jamais_vide() {
        val context = buildShareContext(title = null, author = null, chapterTitle = null, positionLabel = "Chapitre 1")
        assert(context.isNotBlank())
    }

    // Intégrale en deux tomes : « Chapitre 1 » revient dans chacun.
    private val integrale = listOf(
        TableOfContentsEntry(
            "L'Arcane des épées", 0,
            children = listOf(
                TableOfContentsEntry(
                    "Tome 1 — Le Trône du dragon", 1,
                    children = listOf(TableOfContentsEntry("Chapitre 1", 2), TableOfContentsEntry("Chapitre 2", 3)),
                ),
                TableOfContentsEntry(
                    "Tome 2 — La Pierre de l'adieu", 10,
                    children = listOf(
                        TableOfContentsEntry("Chapitre 1", 11),
                        TableOfContentsEntry("Chapitre 2", 11, fragment = "c2"),
                    ),
                ),
            ),
        ),
    )
    private val anchors = mapOf(11 to mapOf("c2" to 500))

    private fun pathAt(chapterIndex: Int, offset: Int, bookTitle: String? = "L'Arcane des épées - Intégrale") =
        tableOfContentsPath(integrale, chapterIndex, offset, { anchors[it].orEmpty() }, bookTitle)

    @Test
    fun le_chemin_situe_le_chapitre_dans_son_tome() {
        assertEquals(listOf("Tome 1 — Le Trône du dragon", "Chapitre 2"), pathAt(3, 40))
        assertEquals(listOf("Tome 2 — La Pierre de l'adieu", "Chapitre 1"), pathAt(11, 120))
    }

    @Test
    fun une_ancre_departage_deux_entrees_du_meme_fichier() {
        assertEquals(listOf("Tome 2 — La Pierre de l'adieu", "Chapitre 2"), pathAt(11, 500))
    }

    @Test
    fun un_fichier_sans_entree_garde_celle_qui_le_precede() {
        assertEquals(listOf("Tome 1 — Le Trône du dragon", "Chapitre 2"), pathAt(7, 0))
    }

    @Test
    fun la_racine_n_est_omise_que_si_elle_redit_le_titre_du_livre() {
        assertEquals(
            listOf("L'Arcane des épées", "Tome 1 — Le Trône du dragon", "Chapitre 1"),
            pathAt(2, 0, bookTitle = "Une autre édition"),
        )
    }

    @Test
    fun avant_la_premiere_entree_le_chemin_est_vide() {
        assertEquals(emptyList<String>(), tableOfContentsPath(integrale.first().children, 0, 0, { emptyMap() }))
    }
}

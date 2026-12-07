package com.inktone.feature.reader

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
}

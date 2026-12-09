package com.inktone.feature.library

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import com.inktone.domain.model.LibraryItem
import com.inktone.domain.model.LibraryItemType
import com.inktone.domain.valueobject.Locator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeNoteMarkdownTest {

    private fun field(text: String, cursor: Int) = TextFieldValue(text, TextRange(cursor))

    @Test
    fun la_marque_se_pose_au_debut_de_la_ligne_du_curseur() {
        val result = field("Première\nDeuxième ligne\nTroisième", cursor = 14).toggledLinePrefix(MarkdownLinePrefix.BULLET)

        assertEquals("Première\n- Deuxième ligne\nTroisième", result.text)
        assertEquals(TextRange(16), result.selection)
    }

    @Test
    fun une_marque_deja_presente_est_retiree() {
        val result = field("# Titre", cursor = 7).toggledLinePrefix(MarkdownLinePrefix.HEADING)

        assertEquals("Titre", result.text)
        assertEquals(TextRange(5), result.selection)
    }

    @Test
    fun une_autre_marque_est_remplacee() {
        val result = field("> cité", cursor = 6).toggledLinePrefix(MarkdownLinePrefix.HEADING)

        assertEquals("# cité", result.text)
        assertEquals(TextRange(6), result.selection)
    }

    @Test
    fun taches_coche_puis_decoche_une_ligne_de_tache() {
        val cochee = field("- [ ] Relire", cursor = 12).toggledLinePrefix(MarkdownLinePrefix.CHECKLIST)
        assertEquals("- [x] Relire", cochee.text)

        val decochee = cochee.toggledLinePrefix(MarkdownLinePrefix.CHECKLIST)
        assertEquals("- [ ] Relire", decochee.text)
    }

    @Test
    fun taches_sur_un_element_de_liste_en_fait_une_tache() {
        val result = field("- Relire", cursor = 8).toggledLinePrefix(MarkdownLinePrefix.CHECKLIST)

        assertEquals("- [ ] Relire", result.text)
        assertEquals(TextRange(12), result.selection)
    }

    @Test
    fun la_dictee_s_insere_au_curseur_separee_du_mot_precedent() {
        val result = field("Début fin", cursor = 5).withDictation("milieu")

        assertEquals("Début milieu fin", result.text)
        assertEquals(TextRange(12), result.selection)
    }

    @Test
    fun une_citation_s_insere_en_paragraphe_au_curseur() {
        val result = field("Avant\nAprès", cursor = 5).withParagraph("> « Passage »")

        assertEquals("Avant\n\n> « Passage »\n\nAprès", result.text)
    }

    @Test
    fun la_source_d_une_citation_reste_dans_la_citation() {
        val item = LibraryItem(
            id = "hl", type = LibraryItemType.HIGHLIGHT, publicationId = "pub", publicationTitle = "L'Odyssée",
            startLocator = Locator("c.xhtml", 0, null, 0), endLocator = null, color = null,
            excerpt = " Heureux qui comme Ulysse ", note = null, isPinned = false, createdAt = 0L,
        )

        assertEquals("> « Heureux qui comme Ulysse »\n> — L'Odyssée", formatHighlightQuote(item))
    }

    @Test
    fun la_mise_en_forme_garde_le_texte_et_distingue_titres_et_taches_cochees() {
        val text = "# Titre\n- [x] Fait\nCorps"
        val styled = styleMarkdown(text, Color.Red, Color.Gray)

        assertEquals(text, styled.text)
        assertTrue(styled.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold && it.start == 0 && it.end == 7 })
        assertTrue(styled.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough && it.start == 14 && it.end == 18 })
        assertTrue("le corps n'est pas mis en forme", styled.spanStyles.none { it.end > 19 })
    }
}

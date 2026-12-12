package com.inktone.feature.library

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.inktone.domain.model.FreeNoteCitation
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
        val quote = QuoteCandidate(
            "hl",
            " Heureux qui comme Ulysse ",
            "pub",
            "L'Odyssée",
            Locator("ch1.xhtml", 0, charOffset = 12),
        )

        assertEquals("> « Heureux qui comme Ulysse »\n> — L'Odyssée", formatHighlightQuote(quote))
    }

    private fun citation(id: String = "c1", excerpt: String = "Heureux qui comme Ulysse") = FreeNoteCitation(
        id = id,
        annotationId = "hl-$id",
        publicationId = "pub",
        publicationTitle = "L'Odyssée",
        excerpt = excerpt,
        locator = Locator("ch1.xhtml", 0, charOffset = 12),
    )

    @Test
    fun la_ligne_d_attribution_est_le_lien_de_la_citation() {
        val quote = citation()
        val text = "Avant\n\n${formatHighlightQuote(quote)}\n\nAprès"

        val range = findCitationTextRanges(text, listOf(quote)).single()

        assertEquals("> — L'Odyssée", text.substring(range.lineStart, range.lineEnd))
        assertEquals("> « Heureux qui comme Ulysse »", text.substring(range.blockStart, range.lineStart).trimEnd())
        assertEquals("> « Heureux qui comme Ulysse »\n> — L'Odyssée", text.substring(range.blockStart, range.blockEnd))
    }

    @Test
    fun deux_passages_du_meme_livre_ne_se_confondent_pas() {
        val premier = citation(id = "c1", excerpt = "Premier passage")
        val second = citation(id = "c2", excerpt = "Second passage")
        val text = "${formatHighlightQuote(premier)}\n\n${formatHighlightQuote(second)}"

        val ranges = findCitationTextRanges(text, listOf(premier, second))

        assertEquals(listOf("c1", "c2"), ranges.map { it.citation.id })
        assertEquals("> « Premier passage »", text.substring(ranges[0].blockStart, ranges[0].lineStart).trimEnd())
        assertEquals("> « Second passage »", text.substring(ranges[1].blockStart, ranges[1].lineStart).trimEnd())
    }

    @Test
    fun effacer_la_citation_retire_tout_son_paragraphe() {
        val quote = citation()
        val text = "Avant\n\n${formatHighlightQuote(quote)}\n\nAprès"
        val range = findCitationTextRanges(text, listOf(quote)).single()

        val result = TextFieldValue(text).withoutCitation(range)

        assertEquals("Avant\n\nAprès", result.text)
    }

    @Test
    fun la_citation_annulee_revient_apres_le_texte_qui_la_precedait() {
        val quote = citation()

        val result = TextFieldValue("Avant\n\nAprès").restoreCitations(
            listOf(CitationRemoval(quote, beforeContext = "Avant", afterContext = "Après")),
        )

        assertEquals("Avant\n\n${formatHighlightQuote(quote)}\n\nAprès", result.text)
        assertEquals(1, findCitationTextRanges(result.text, listOf(quote)).size)
    }

    @Test
    fun la_puce_d_une_citation_ne_prend_pas_la_couleur_d_un_texte_cite() {
        val quote = citation()
        val text = "${formatHighlightQuote(quote)}\n> Une autre citation sans lien"
        val styled = styleMarkdown(text, Color.Red, Color.Gray, accentColor = Color.Blue)

        val titleStart = text.indexOf("L'Odyssée")
        assertTrue(
            "seul le titre du livre porte l'accent",
            styled.spanStyles.any {
                it.item.color == Color.Blue && it.start == titleStart && it.end == titleStart + "L'Odyssée".length
            },
        )
        assertTrue(
            "le texte cité garde la couleur estompée",
            styled.spanStyles.any { it.item.color == Color.Gray && it.start == text.indexOf("Une autre citation") },
        )
    }

    @Test
    fun les_marqueurs_de_citation_ne_s_affichent_pas() {
        val quote = citation()
        val text = formatHighlightQuote(quote)
        val styled = styleMarkdown(text, Color.Red, Color.Gray, accentColor = Color.Blue)

        val hidden = styled.spanStyles.filter { it.item.fontSize == 0.sp && it.item.color == Color.Transparent }
        assertEquals(
            "le chevron de citation et le tiret d'attribution sont effacés",
            listOf(0 to 2, text.indexOf("> — ") to text.indexOf("> — ") + 4),
            hidden.map { it.start to it.end },
        )
        assertEquals("le texte tapé n'est pas réécrit", text, styled.text)
    }

    @Test
    fun la_mise_en_forme_garde_le_texte_et_distingue_titres_et_taches_cochees() {
        val text = "# Titre\n- [x] Fait\nCorps"
        val styled = styleMarkdown(text, Color.Red, Color.Gray)

        assertEquals(text, styled.text)
        assertTrue(styled.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 0 && it.end == 7 })
        assertTrue(styled.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough && it.start == 14 && it.end == 18 })
        assertTrue("le corps n'est pas mis en forme", styled.spanStyles.none { it.end > 19 })
    }
}

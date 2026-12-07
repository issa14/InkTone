package com.inktone.domain.service

import com.inktone.domain.valueobject.ContentLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lot 21 — contrat du découpeur de phrases unifié (source unique EPUB /
 * PDF / TXT). Les tests portent sur les cas que la regex naïve
 * `(?<=[.!?])\s+` cassait : abréviations françaises, ellipses, guillemets,
 * et sur le contrat de stabilité des offsets (substring == phrase).
 */
class SentenceSplitterTest {

    private fun split(text: String) = SentenceSplitter.split(text, ContentLanguage.FRENCH)

    private fun splitEnglish(text: String) = SentenceSplitter.split(text, ContentLanguage.ENGLISH)

    // ───── Abréviations françaises ─────

    @Test
    fun ne_decoupe_pas_apres_m_dot() {
        val sentences = split("M. Dupont arriva. Il salua.")
        assertEquals(listOf("M. Dupont arriva.", "Il salua."), sentences.map { it.first })
    }

    @Test
    fun ne_decoupe_pas_apres_mme_ni_dr() {
        val sentences = split("Mme Martin et Dr Petit sont venus. Ensuite ils partirent.")
        assertEquals(
            listOf("Mme Martin et Dr Petit sont venus.", "Ensuite ils partirent."),
            sentences.map { it.first },
        )
    }

    /**
     * Audit UX D70 : « etc. » suivi d'une majuscule termine la phrase (son
     * point vaut point final) ; suivi d'une minuscule, la phrase continue.
     */
    @Test
    fun etc_termine_la_phrase_devant_une_majuscule_mais_pas_devant_une_minuscule() {
        assertEquals(
            listOf("Il apporta livres, cahiers, etc.", "Puis il sortit."),
            split("Il apporta livres, cahiers, etc. Puis il sortit.").map { it.first },
        )
        assertEquals(
            listOf("Il apporta livres, cahiers, etc. et repartit."),
            split("Il apporta livres, cahiers, etc. et repartit.").map { it.first },
        )
    }

    /** Audit UX D70 : un mois en fin de phrase ne fusionne plus avec la suivante. */
    @Test
    fun un_mois_en_fin_de_phrase_termine_la_phrase() {
        assertEquals(
            listOf("Il partit en mai.", "Le lendemain, il revint."),
            split("Il partit en mai. Le lendemain, il revint.").map { it.first },
        )
    }

    @Test
    fun une_abreviation_suivie_d_un_nombre_ne_coupe_pas_la_phrase() {
        assertEquals(
            listOf("Voir t. 2, p. 45 pour le détail."),
            split("Voir t. 2, p. 45 pour le détail.").map { it.first },
        )
    }

    @Test
    fun ne_decoupe_pas_apres_p_ex() {
        // "p. ex." est une abréviation composée : aucun point ne termine la phrase.
        val sentences = split("Voir p. ex. le chapitre trois. Il est clair.")
        assertEquals(listOf("Voir p. ex. le chapitre trois.", "Il est clair."), sentences.map { it.first })
    }

    // Lot 21 (correctif) — le filtre d'abréviations doit reconnaître le
    // dernier mot d'un segment même quand il est précédé d'un saut de
    // ligne plutôt que d'une espace ASCII : c'est la forme que produisent
    // PDFium (une ligne visuelle par `\r\n`) et un TXT dur-wrappé, les
    // deux formats visés par l'unification du découpage.

    @Test
    fun ne_decoupe_pas_apres_une_abreviation_precedee_d_un_saut_de_ligne() {
        val sentences = split(
            "La liste continue\nM. Dupont a confirmé. Il partit ensuite.",
        )
        assertEquals(
            listOf("La liste continue\nM. Dupont a confirmé.", "Il partit ensuite."),
            sentences.map { it.first },
        )
    }

    @Test
    fun ne_decoupe_pas_apres_une_abreviation_precedee_d_un_saut_de_ligne_crlf() {
        val sentences = split(
            "La liste continue\r\nM. Dupont a confirmé. Il partit ensuite.",
        )
        assertEquals(
            listOf("La liste continue\r\nM. Dupont a confirmé.", "Il partit ensuite."),
            sentences.map { it.first },
        )
    }

    // ───── Ponctuation forte simple ─────

    @Test
    fun decoupe_sur_point_et_exclamation() {
        val sentences = split("Première phrase. Seconde ! Troisième ?")
        assertEquals(
            listOf("Première phrase.", "Seconde !", "Troisième ?"),
            sentences.map { it.first },
        )
    }

    // ───── Ellipses ─────

    @Test
    fun ne_crashe_pas_sur_une_ellipse_et_decoupe_autour() {
        // ICU FR traite l'ellipse comme une frontière ; ce qui compte est
        // qu'aucune exception ne surgisse et que les offsets restent exacts.
        val text = "Attendez… Voilà la suite."
        val sentences = split(text)
        assertTrue(sentences.isNotEmpty())
        sentences.forEach { (sentence, start, end) ->
            assertEquals(sentence, text.substring(start, end))
        }
    }

    // ───── Guillemets français ─────

    @Test
    fun ne_decoupe_pas_au_milieu_d_un_dialogue_guillemete() {
        val text = "« Bonjour », dit-il."
        val sentences = split(text)
        assertEquals(listOf("« Bonjour », dit-il."), sentences.map { it.first })
    }

    // ───── Contrat de stabilité des offsets ─────

    @Test
    fun les_offsets_sont_exacts_dans_l_espace_du_texte_source() {
        val text = "Bonjour le monde. Ceci est un test."
        val sentences = split(text)

        assertEquals(2, sentences.size)
        val (premiere, start0, end0) = sentences[0]
        assertEquals("Bonjour le monde.", premiere)
        assertEquals(0, start0)
        assertEquals(17, end0)
        assertEquals(premiere, text.substring(start0, end0))

        val (seconde, start1, end1) = sentences[1]
        assertEquals("Ceci est un test.", seconde)
        assertEquals(18, start1)
        assertEquals(35, end1) // "Ceci est un test." = 17 caractères (18+17)
        assertEquals(seconde, text.substring(start1, end1))
    }

    @Test
    fun texte_vide_ou_blanc_renvoie_aucune_phrase() {
        assertTrue(split("").isEmpty())
        assertTrue(split("   \n  ").isEmpty())
    }

    // ───── Anglais (Lot Lecture anglaise) ─────

    @Test
    fun en_anglais_ne_decoupe_pas_apres_un_titre() {
        val sentences = splitEnglish("Mr. Bennet replied that he had not. Dr. Manette was silent.")
        assertEquals(listOf("Mr. Bennet replied that he had not.", "Dr. Manette was silent."), sentences.map { it.first })
    }

    @Test
    fun en_anglais_les_abreviations_latines_ne_coupent_que_devant_une_minuscule() {
        assertEquals(
            listOf("Bring fruit, e.g. apples and pears."),
            splitEnglish("Bring fruit, e.g. apples and pears.").map { it.first },
        )
        assertEquals(
            listOf("He sold books, maps, etc.", "Then he left."),
            splitEnglish("He sold books, maps, etc. Then he left.").map { it.first },
        )
    }

    @Test
    fun en_anglais_un_numero_ou_une_page_ne_coupe_pas() {
        assertEquals(listOf("See No. 5 on p. 12 for details."), splitEnglish("See No. 5 on p. 12 for details.").map { it.first })
    }

    @Test
    fun en_anglais_jr_en_fin_de_phrase_coupe() {
        assertEquals(
            listOf("The letter was from John Smith Jr.", "He had written it in haste."),
            splitEnglish("The letter was from John Smith Jr. He had written it in haste.").map { it.first },
        )
    }

    @Test
    fun en_anglais_les_contractions_et_guillemets_restent_dans_la_phrase() {
        val text = "\u201cI don\u2019t know,\u201d she said. \u201cIt\u2019s none of my business.\u201d"
        val sentences = splitEnglish(text)
        assertEquals(2, sentences.size)
        sentences.forEach { (sentence, start, end) -> assertEquals(sentence, text.substring(start, end)) }
    }

    @Test
    fun la_langue_change_les_frontieres_pas_le_texte() {
        val text = "Mme Dubois arriva vers 5 p.m. Mr. Smith l\u2019attendait. Il salua."
        listOf(ContentLanguage.FRENCH, ContentLanguage.ENGLISH).forEach { language ->
            SentenceSplitter.split(text, language).forEach { (sentence, start, end) ->
                assertEquals(sentence, text.substring(start, end))
            }
        }
    }
}

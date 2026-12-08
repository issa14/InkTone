package com.inktone.feature.settings

import com.inktone.core.ui.UiText
import com.inktone.domain.model.PronunciationRule
import org.junit.Assert.assertEquals
import org.junit.Test

class PronunciationRuleDisplayTest {

    private fun rule(
        original: String = "Gu",
        replacement: String = "Gou",
        isRegex: Boolean = false,
        isEnabled: Boolean = true,
        wholeWord: Boolean = false,
        label: String? = null,
    ) = PronunciationRule("r", original, replacement, isRegex, isEnabled, wholeWord, label)

    @Test
    fun une_regle_simple_se_presente_par_son_mot_et_sa_lecture() {
        val r = rule(wholeWord = true)
        assertEquals("Gu", ruleTitle(r))
        assertEquals(UiText(R.string.pronunciation_reads_as, "Gou"), ruleReading(r))
        assertEquals(R.string.pronunciation_tag_whole_word, ruleTag(r))
    }

    @Test
    fun une_regle_avancee_nommee_cache_son_motif() {
        val r = rule(original = "\\b[Hh]a(?: [Hh]a)+\\b", replacement = "Ah, ah, ah", isRegex = true, label = "Rires")
        assertEquals("Rires", ruleTitle(r))
        assertEquals(R.string.pronunciation_tag_advanced, ruleTag(r))
    }

    @Test
    fun une_regle_avancee_sans_nom_montre_son_motif() {
        val r = rule(original = "\\bHa\\b", isRegex = true, label = " ")
        assertEquals("\\bHa\\b", ruleTitle(r))
    }

    @Test
    fun un_remplacement_vide_n_est_pas_lu() {
        assertEquals(UiText(R.string.pronunciation_not_read), ruleReading(rule(original = "*", replacement = "")))
    }

    @Test
    fun l_etat_desactive_prime_sur_le_mode() {
        assertEquals(R.string.pronunciation_tag_disabled, ruleTag(rule(isEnabled = false, wholeWord = true)))
        assertEquals(null, ruleTag(rule()))
    }
}

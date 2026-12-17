package com.inktone.infrastructure.parser

import com.inktone.domain.model.BlockAlignment
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class CssStylingTest {
    private fun effect(css: String, html: String): CssEffect {
        val element = Jsoup.parse(html).body().child(0)
        return StyleSheet.parse(css).effectFor(element)
    }

    @Test
    fun une_classe_en_italique_et_en_gras() {
        val css = ".a { font-style: italic } .b { font-weight: 700 }"
        assertEquals(CssEffect(italic = true), effect(css, "<p class=\"a\">x</p>"))
        assertEquals(CssEffect(bold = true), effect(css, "<p class=\"b\">x</p>"))
    }

    @Test
    fun la_derniere_regle_l_emporte_et_normal_annule() {
        val css = ".a { font-style: italic } p.a { font-style: normal }"
        assertEquals(false, effect(css, "<p class=\"a\">x</p>").italic)
    }

    @Test
    fun le_contenu_masque_est_reconnu() {
        assertEquals(true, effect(".n { display:none }", "<div class=\"n\">x</div>").hidden)
        assertEquals(true, parseDeclarations("visibility: hidden").hidden)
    }

    @Test
    fun les_regles_arobase_les_pseudo_elements_et_les_etats_sont_ignores() {
        val css = "@media print { p { font-style: italic } } p::first-letter { font-weight: bold } p:first-line { font-weight: bold } " +
            "p:hover { font-style: italic } p:unknown-pseudo(x { font-style: italic }"
        assertEquals(CssEffect(), effect(css, "<p>x</p>"))
    }

    @Test
    fun les_selecteurs_composes_visent_les_elements_de_leur_contexte() {
        val html = "<div class=\"toc\"><ul><li id=\"a\">x</li></ul></div><p>un</p><p>deux</p><blockquote><p>trois</p></blockquote>"
        val body = Jsoup.parse(html).body()
        val sheet = StyleSheet.parse(".toc li { font-style: italic } p + p { font-weight: bold } blockquote > p:first-child { text-align: center }")
        assertEquals(true, sheet.effectFor(body.getElementById("a")!!).italic)
        val paragraphs = body.select("p")
        assertEquals(null, sheet.effectFor(paragraphs[0]).bold)
        assertEquals(true, sheet.effectFor(paragraphs[1]).bold)
        assertEquals(BlockAlignment.CENTER, sheet.effectFor(paragraphs[2]).align)
    }

    @Test
    fun la_regle_la_plus_specifique_l_emporte_quel_que_soit_son_rang() {
        val css = "#x { font-style: normal } p.a { font-style: italic } .a { font-weight: bold } p { font-weight: normal }"
        assertEquals(CssEffect(italic = false, bold = true), effect(css, "<p id=\"x\" class=\"a\">x</p>"))
        assertEquals("une négation compte comme son argument", true, effect("p:not(#z) { font-style: italic } p.a { font-style: normal }", "<p class=\"a\">x</p>").italic)
    }

    @Test
    fun une_liste_de_selecteurs_s_applique_a_chacun() {
        val css = "em, .k { font-weight: bold }"
        assertEquals(true, effect(css, "<em>x</em>").bold)
        assertEquals(true, effect(css, "<span class=\"k\">x</span>").bold)
    }

    @Test
    fun l_alignement_est_reconnu_et_le_justifie_revient_au_reglage_du_lecteur() {
        assertEquals(BlockAlignment.CENTER, parseDeclarations("text-align: center").align)
        assertEquals(BlockAlignment.END, parseDeclarations("text-align: right").align)
        assertEquals(BlockAlignment.START, parseDeclarations("text-align: justify").align)
        assertEquals(BlockAlignment.CENTER, effect(".c { text-align:center }", "<p class=\"c\">x</p>").align)
    }

    @Test
    fun le_retrait_de_premiere_ligne_est_converti_en_em() {
        assertEquals(CssLength(1.5f), parseDeclarations("text-indent: 1.5em").indent)
        assertEquals(CssLength(1f), parseDeclarations("text-indent: 16px").indent)
        assertEquals(CssLength(0f), parseDeclarations("text-indent: 0").indent)
        assertEquals("un pourcentage se rapporte à la largeur", CssLength(0f, 0.05f), parseDeclarations("text-indent: 5%").indent)
        assertEquals("borné comme un retrait en em", CssLength(0f, 0.2f), parseDeclarations("text-indent: 50%").indent)
        assertEquals(CssLength(3f), parseDeclarations("text-indent: 40em").indent)
    }

    @Test
    fun la_feuille_ajoutee_apres_l_emporte_sur_la_precedente_a_specificite_egale() {
        val element = Jsoup.parse("<p class=\"a\">x</p>").body().child(0)
        val first = StyleSheet.parse(".a { font-style: italic; font-weight: bold }")
        val second = StyleSheet.parse(".a { font-style: normal }")
        assertEquals(CssEffect(italic = false, bold = true), (first + second).effectFor(element))
        assertEquals(CssEffect(italic = true, bold = true), (second + first).effectFor(element))
    }

    @Test
    fun chaque_regle_d_une_longue_feuille_garde_son_selecteur() {
        val css = (0 until 500).joinToString("\n") { ".c$it { text-indent: ${it % 3}em }" }
        val sheet = StyleSheet.parse(css)
        assertEquals(CssEffect(indent = CssLength(1f)), sheet.effectFor(Jsoup.parse("<p class=\"c499\">x</p>").body().child(0)))
        assertEquals(CssEffect(indent = CssLength(0f)), sheet.effectFor(Jsoup.parse("<p class=\"c0\">x</p>").body().child(0)))
        assertEquals(CssEffect(), sheet.effectFor(Jsoup.parse("<p class=\"c500\">x</p>").body().child(0)))
    }

    @Test
    fun la_taille_de_police_est_relative_ou_absolue() {
        assertEquals(CssFontSize(relative = true, 0.8f), parseDeclarations("font-size: 0.8em").fontSize)
        assertEquals(CssFontSize(relative = true, 1.5f), parseDeclarations("font-size: 150%").fontSize)
        assertEquals(CssFontSize(relative = false, 1.5f), parseDeclarations("font-size: 24px").fontSize)
        assertEquals(CssFontSize(relative = false, 1f), parseDeclarations("font-size: 12pt").fontSize)
        assertEquals(CssFontSize(relative = false, 2f), parseDeclarations("font-size: 2rem").fontSize)
        assertEquals(CssFontSize(relative = true, 0.83f), parseDeclarations("font-size: smaller").fontSize)
        assertEquals(CssFontSize(relative = false, 0.89f), parseDeclarations("font-size: small").fontSize)
        assertEquals(null, parseDeclarations("font-size: calc(1em + 2px)").fontSize)
        assertEquals(null, parseDeclarations("font-size: -1em").fontSize)
    }

    @Test
    fun la_marge_de_debut_vient_de_la_propriete_ou_du_raccourci() {
        assertEquals(CssLength(1f), parseDeclarations("margin-left: 16px").marginLeft)
        assertEquals(CssLength(2f), parseDeclarations("margin: 0 2em").marginLeft)
        assertEquals(CssLength(3f), parseDeclarations("padding: 0 1em 0 3em").paddingLeft)
        assertEquals(CssLength(0.5f), parseDeclarations("padding: 0.5em").paddingLeft)
        assertEquals(CssLength(0f, 0.1f), parseDeclarations("margin-left: 10%").marginLeft)
        assertEquals(CssLength(0f, 0.05f), parseDeclarations("margin: 0% 5% 0% 5%").marginRight)
        assertEquals(CssLength(0f, 0.02f), parseDeclarations("margin: 2% 0").marginTop)
        assertEquals(CssLength(0f, 0.3f), parseDeclarations("margin-top: 30%").marginTop)
        assertEquals(CssLength(1.5f), parseDeclarations("margin: 0 0 1.5em").marginBottom)
        assertEquals(CssLength(0f, 0.4f), parseDeclarations("padding-top: 40%").paddingTop)
        assertEquals(CssLength(2f), parseDeclarations("padding: 1em 0 2em").paddingBottom)
        assertEquals(CssLength(1f), parseDeclarations("padding: 1em 0 2em").paddingTop)
        assertEquals(null, parseDeclarations("margin: 0 auto").marginLeft)
        assertEquals(CssLength(1f), parseDeclarations("padding: 0 1em 0 3em").paddingRight)
        assertEquals(CssLength(2f), parseDeclarations("margin-inline-start: 2em").marginInlineStart)
        assertEquals(CssLength(-1f), parseDeclarations("text-indent: -1em").indent)
    }

    @Test
    fun l_attribut_style_est_lu() {
        assertEquals(CssEffect(italic = true, bold = true, color = 0xFF0000), parseDeclarations("font-style:italic; font-weight:bold; color:red"))
    }

    @Test
    fun `parseColor lit les ecritures courantes d'une couleur`() {
        assertEquals(0x8B0000, parseColor("#8b0000"))
        assertEquals(0xFF0000, parseColor("#F00"))
        assertEquals(0x112233, parseColor("#112233cc"))
        assertEquals(0x00804D, parseColor("rgb(0, 128, 77)"))
        assertEquals(0xFF0000, parseColor("rgba(100%, 0%, 0%, 0.5)"))
        assertEquals(0x000080, parseColor("Navy"))
        assertEquals(0, parseColor("initial"))
        assertEquals(null, parseColor("inherit"))
        assertEquals(null, parseColor("#12"))
        assertEquals(0x8B0000, parseDeclarations("color: #8B0000 !important").color)
    }
}

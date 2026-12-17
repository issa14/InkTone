package com.inktone.feature.reader

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import com.inktone.domain.model.AnnotationKind
import com.inktone.domain.model.AnnotationColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontFamily as ComposeFontFamily
import com.inktone.core.designsystem.OpenDyslexicFamily
import com.inktone.core.designsystem.SourceSerifFamily
import com.inktone.core.designsystem.calculateContrastRatio
import com.inktone.domain.model.EffectiveReadingSettings
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.ReadingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lot 9 — ThemeColors dérive désormais du ReadingTheme résolu (couleurs hex), plus d'un enum fermé. */
class ThemeColorTest {

    @Test
    fun theme_obsidienne_a_un_fond_noir_et_un_texte_clair_adouci() {
        assertEquals(Color.Black, ThemeColors.background(ReadingTheme.OBSIDIENNE))
        assertContrasteAdouci(ReadingTheme.OBSIDIENNE)
    }

    @Test
    fun theme_sepia_vintage_utilise_un_fond_beige_et_un_texte_sombre() {
        assertEquals(Color(0xFFF4ECD8), ThemeColors.background(ReadingTheme.SEPIA_VINTAGE))
        assertNotEquals(Color.White, ThemeColors.text(ReadingTheme.SEPIA_VINTAGE))
    }

    @Test
    fun theme_papier_clair_a_un_fond_clair_et_un_texte_sombre_adoucis() {
        assertContrasteAdouci(ReadingTheme.PAPIER_CLAIR)
    }

    /** Audit UI P1-10 : très lisible (≥ 15:1) sans le 21:1 du noir et blanc purs. */
    private fun assertContrasteAdouci(theme: ReadingTheme) {
        val ratio = calculateContrastRatio(ThemeColors.background(theme), ThemeColors.text(theme))
        assertTrue("${theme.id} : $ratio", ratio in 15.0..20.0)
    }

    @Test
    fun accent_et_surlignage_derivent_bien_de_leurs_propres_champs_hex() {
        val theme = ReadingTheme.PAPIER_CLAIR
        assertNotEquals(ThemeColors.background(theme), ThemeColors.accent(theme))
        assertNotEquals(ThemeColors.accent(theme), ThemeColors.highlight(theme))
    }

    @Test
    fun la_couleur_des_liens_se_lit_sur_le_fond_de_chaque_theme_integre() {
        ReadingTheme.BUILT_IN.forEach { theme ->
            val ratio = calculateContrastRatio(ThemeColors.background(theme), ThemeColors.link(theme))
            assertTrue("${theme.id} : $ratio", ratio >= 4.5)
            assertNotEquals("${theme.id} : lien confondu avec le texte", ThemeColors.text(theme), ThemeColors.link(theme))
        }
    }

    @Test
    fun un_accent_illisible_sur_le_fond_est_rapproche_du_texte() {
        val theme = ReadingTheme.OBSIDIENNE.copy(accentColorHex = "#101010")
        assertTrue(calculateContrastRatio(ThemeColors.background(theme), ThemeColors.link(theme)) >= 4.5)
    }

    // ───── Lot 9 — effectiveFontFamily (Tâche 9.2, piège pagination) ─────

    @Test
    fun la_preference_explicite_de_police_gagne_sur_celle_du_theme() {
        val settings = EffectiveReadingSettings(theme = ReadingTheme.OBSIDIENNE.id, fontSize = 18, fontFamily = FontFamily.OPEN_DYSLEXIC)
        assertEquals(FontFamily.OPEN_DYSLEXIC, ThemeColors.effectiveFontFamily(settings, ReadingTheme.OBSIDIENNE))
    }

    @Test
    fun sans_preference_explicite_la_police_du_theme_actif_s_applique() {
        val settings = EffectiveReadingSettings(theme = ReadingTheme.OBSIDIENNE.id, fontSize = 18, fontFamily = FontFamily.DEFAULT)
        assertEquals(ReadingTheme.OBSIDIENNE.fontFamily, ThemeColors.effectiveFontFamily(settings, ReadingTheme.OBSIDIENNE))
    }

    @Test
    fun toComposeFontFamily_distingue_bien_serif_et_sans_serif() {
        assertEquals(ComposeFontFamily.Serif, ThemeColors.toComposeFontFamily(FontFamily.SERIF))
        assertEquals(ComposeFontFamily.SansSerif, ThemeColors.toComposeFontFamily(FontFamily.SANS_SERIF))
        assertNotEquals(ThemeColors.toComposeFontFamily(FontFamily.SERIF), ThemeColors.toComposeFontFamily(FontFamily.SANS_SERIF))
    }

    // ───── Lot 21 — OpenDyslexic réellement rendue (tâche 1) ─────

    @Test
    fun toComposeFontFamily_rend_open_dyslexic_et_non_un_repli_sans_serif() {
        // Non-régression de l'écart intention↔code : le préréglage
        // d'accessibilité force OPEN_DYSLEXIC, qui doit produire la police
        // embarquée et JAMAIS un repli SansSerif silencieux.
        assertEquals(OpenDyslexicFamily, ThemeColors.toComposeFontFamily(FontFamily.OPEN_DYSLEXIC))
        assertNotEquals(ComposeFontFamily.SansSerif, ThemeColors.toComposeFontFamily(FontFamily.OPEN_DYSLEXIC))
    }

    // ───── Lot 21, tâche 10 — Source Serif 4 (police française à empattements) ─────

    @Test
    fun toComposeFontFamily_rend_source_serif_embarque_et_non_serif_systeme() {
        assertEquals(SourceSerifFamily, ThemeColors.toComposeFontFamily(FontFamily.SOURCE_SERIF))
        // La police embarquée est distincte du Serif système générique.
        assertNotEquals(ComposeFontFamily.Serif, ThemeColors.toComposeFontFamily(FontFamily.SOURCE_SERIF))
    }

    @Test
    fun la_narration_reste_lisible_dans_chaque_theme() {
        for (theme in ReadingTheme.BUILT_IN) {
            val colors = ThemeColors.narration(theme)
            val background = ThemeColors.background(theme)
            val word = minOf(
                calculateContrastRatio(colors.wordPill, colors.word),
                calculateContrastRatio(colors.sentence, colors.word),
            )
            val sentence = calculateContrastRatio(background, colors.sentence)
            val text = calculateContrastRatio(colors.sentence, colors.text)
            assertTrue("${theme.id} phrase visible : $sentence", sentence >= 1.18)
            assertTrue("${theme.id} texte sur phrase : $text", text >= ThemeColors.WORD_HIGHLIGHT_MIN_CONTRAST)
            val read = calculateContrastRatio(background, colors.readScrim.compositeOver(colors.text))
            assertTrue("${theme.id} mot : $word", word >= ThemeColors.NARRATION_MIN_CONTRAST)
            assertTrue("${theme.id} lu : $read", read >= ThemeColors.NARRATION_MIN_CONTRAST)
            assertNotEquals("${theme.id} : le mot doit se distinguer du texte", colors.text, colors.word)
        }
    }

    @Test
    fun un_theme_personnalise_derive_une_narration_lisible() {
        for (builtIn in ReadingTheme.BUILT_IN) {
            val theme = builtIn.copy(id = "perso_${builtIn.id}", isBuiltIn = false)
            val colors = ThemeColors.narration(theme)
            val word = calculateContrastRatio(colors.wordPill, colors.word)
            assertTrue("${theme.id} mot : $word", word >= ThemeColors.NARRATION_MIN_CONTRAST)
            assertNotEquals(ThemeColors.background(theme), colors.sentence)
        }
    }

    /**
     * Audit UX 6 : la phrase narrée ne se confond pas avec un surlignage jaune tel qu'il
     * s'affiche sur la page. Écart perceptif CIE76 ; Sépia et Sauge, aux phrases ambrées,
     * sont les plus proches (≈ 10, nettement visible côte à côte).
     */
    @Test
    fun la_phrase_narree_se_distingue_du_surlignage_jaune() {
        for (theme in ReadingTheme.BUILT_IN) {
            val yellow = annotationSpanStyle(AnnotationKind.HIGHLIGHT, AnnotationColor.YELLOW).background
                .compositeOver(ThemeColors.background(theme))
            val distance = deltaE(ThemeColors.narration(theme).sentence, yellow)
            assertTrue("${theme.id} écart : $distance", distance >= 9.5)
        }
    }

    private fun deltaE(a: Color, b: Color): Double {
        fun lab(c: Color): DoubleArray {
            fun lin(v: Float) = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            val (r, g, bl) = Triple(lin(c.red), lin(c.green), lin(c.blue))
            fun f(t: Double) = if (t > 0.008856) Math.cbrt(t) else 7.787 * t + 16.0 / 116
            val x = f((0.4124 * r + 0.3576 * g + 0.1805 * bl) / 0.95047)
            val y = f(0.2126 * r + 0.7152 * g + 0.0722 * bl)
            val z = f((0.0193 * r + 0.1192 * g + 0.9505 * bl) / 1.08883)
            return doubleArrayOf(116 * y - 16, 500 * (x - y), 200 * (y - z))
        }
        val (la, lb) = lab(a) to lab(b)
        return Math.sqrt(la.indices.sumOf { (la[it] - lb[it]) * (la[it] - lb[it]) })
    }

    /** Audit UX 18 : les illustrations ne s'atténuent qu'en thème sombre. */
    @Test
    fun les_illustrations_ne_sont_attenuees_qu_en_theme_sombre() {
        assertNull(ThemeColors.imageFilter(ReadingTheme.PAPIER_CLAIR))
        assertNull(ThemeColors.imageFilter(ReadingTheme.SEPIA_VINTAGE))
        assertNotNull(ThemeColors.imageFilter(ReadingTheme.OBSIDIENNE))
        assertNotNull(ThemeColors.imageFilter(ReadingTheme.NOIR_ABSOLU_AMOLED))
    }

    /** Audit UI P0-2 : commandes du HUD lisibles dans chaque thème intégré (3:1, élément d'interface). */
    @Test
    fun les_commandes_du_hud_restent_lisibles_dans_chaque_theme() {
        for (theme in ReadingTheme.BUILT_IN) {
            val bar = ThemeColors.barSurface(theme)
            val icon = androidx.compose.ui.graphics.lerp(bar, ThemeColors.barContent(theme), 0.87f)
            val accent = ThemeColors.accent(theme)
            assertTrue("${theme.id} icônes", calculateContrastRatio(icon, bar) >= 3.0)
            assertTrue("${theme.id} accent", calculateContrastRatio(accent, bar) >= 3.0)
            assertTrue("${theme.id} icône Lecture", calculateContrastRatio(ThemeColors.onAccent(theme), accent) >= 3.0)
        }
    }

    /** Chapitre en cours de la table des matières : texte du thème sur le conteneur sélectionné. */
    @Test
    fun le_texte_reste_lisible_sur_le_conteneur_selectionne_de_chaque_theme() {
        ReadingTheme.BUILT_IN.forEach { theme ->
            val ratio = calculateContrastRatio(ThemeColors.selectedContainer(theme), ThemeColors.barContent(theme))
            assertTrue("${theme.id} : $ratio < 4.5", ratio >= 4.5)
        }
    }

    /** Texte sélectionné : lisible sur le fond de sélection de chaque thème intégré. */
    @Test
    fun le_texte_reste_lisible_sous_la_selection_de_chaque_theme() {
        ReadingTheme.BUILT_IN.forEach { theme ->
            val selection = ThemeColors.selectionBackground(theme)
            val composed = androidx.compose.ui.graphics.lerp(ThemeColors.background(theme), selection.copy(alpha = 1f), selection.alpha)
            val ratio = calculateContrastRatio(composed, ThemeColors.text(theme))
            assertTrue("${theme.id} : $ratio < 4.5", ratio >= 4.5)
        }
    }

    @Test
    fun `une couleur du livre se lit sur chaque theme, sombre compris`() {
        val bookColors = listOf(0x000080, 0x8B0000, 0x006400, 0xFFD700, 0xFFFFFF, 0x4B0082)
        ReadingTheme.BUILT_IN.forEach { theme ->
            val book = ThemeColors.bookText(theme)
            bookColors.forEach { rgb ->
                val ratio = calculateContrastRatio(ThemeColors.background(theme), book.readable(rgb))
                assertTrue("${theme.id} : %06x à $ratio:1".format(rgb), ratio >= 4.5)
            }
        }
    }

    @Test
    fun `une couleur du livre deja lisible garde sa teinte`() {
        assertEquals(Color(0xFF8B0000), ThemeColors.bookText(ReadingTheme.PAPIER_CLAIR).readable(0x8B0000))
    }
}

package com.inktone.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Le libellé choisi reste lisible et le curseur se détache de sa piste, dans l'interface
 * comme dans les panneaux du Lecteur, qui aplatissent les conteneurs sur la surface du
 * thème de lecture (`ReadingThemeScope`).
 */
class SegmentedControlColorsTest {

    /** Rôles tels que `ReadingThemeScope` les écrit : surface de barre, texte, accent. */
    private fun readerScheme(base: ColorScheme, background: Long, text: Long, accent: Long): ColorScheme {
        val surface = lerp(Color(background), Color(text), 0.10f)
        return base.copy(
            surface = surface,
            onSurface = Color(text),
            surfaceContainerLowest = surface,
            surfaceContainerHighest = surface,
            surfaceBright = base.surfaceBright,
            primary = Color(accent),
        )
    }

    private val schemes = mapOf(
        "app claire" to InkToneLightColorScheme,
        "app sombre" to InkToneDarkColorScheme,
        "Obsidienne, app claire" to readerScheme(InkToneLightColorScheme, 0xFF000000, 0xFFE6E3DE, 0xFFA698E1),
        "Obsidienne, app sombre" to readerScheme(InkToneDarkColorScheme, 0xFF000000, 0xFFE6E3DE, 0xFFA698E1),
        "Papier clair" to readerScheme(InkToneLightColorScheme, 0xFFFBFAF7, 0xFF1C1B1A, 0xFF5B47C2),
        "Sépia" to readerScheme(InkToneLightColorScheme, 0xFFF4ECD8, 0xFF3B2F22, 0xFF8D6E63),
        "Sauge" to readerScheme(InkToneLightColorScheme, 0xFFE8ECD7, 0xFF33402D, 0xFF5E7252),
    )

    @Test
    fun le_libelle_choisi_atteint_4_5_sur_le_curseur() {
        schemes.forEach { (name, scheme) ->
            val colors = segmentedControlColors(scheme)
            val ratio = calculateContrastRatio(colors.thumb, colors.selectedText)
            assertTrue("$name : $ratio", ratio >= 4.5)
        }
    }

    @Test
    fun le_curseur_se_detache_de_la_piste() {
        schemes.forEach { (name, scheme) ->
            val colors = segmentedControlColors(scheme)
            val ratio = calculateContrastRatio(colors.thumb, colors.track)
            assertTrue("$name : $ratio", ratio >= 1.2)
        }
    }
}

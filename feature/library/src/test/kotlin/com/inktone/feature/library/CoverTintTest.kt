package com.inktone.feature.library

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTintTest {

    private fun cover(vararg parts: Pair<Long, Int>) =
        parts.flatMap { (color, count) -> List(count) { color.toInt() } }.toIntArray()

    @Test
    fun unTitreBleuSurPapierBlancDonneUneTeinteBleue() {
        val hue = dominantHue(cover(0xFFFFFFFF to 900, 0xFF1C6FA8 to 100))
        assertNotNull(hue)
        assertTrue("$hue", hue!! in 190f..220f)
    }

    @Test
    fun uneCouvertureSansCouleurNaPasDeTeinte() {
        assertNull(dominantHue(cover(0xFFFFFFFF to 500, 0xFF000000 to 300, 0xFF808080 to 200)))
        assertNull(dominantHue(IntArray(0)))
    }

    @Test
    fun lesRougesDePartEtDAutreDuZeroRestentRouges() {
        val hue = dominantHue(cover(0xFFE0102A to 500, 0xFFE02A10 to 500))!!
        assertTrue("$hue", hue < 15f || hue > 345f)
    }

    @Test
    fun uneCouvertureSombreDonneLaMemeTeinteQuUneVive() {
        assertEquals(dominantHue(cover(0xFFFF0000 to 100))!!, dominantHue(cover(0xFF400000 to 100))!!, 1f)
    }

    @Test
    fun lAccentTientLeContrasteDuTexteSurLesCartesClaireEtSombreQuelleQueSoitLaTeinte() {
        // Cartes réelles : ivoire du thème clair, encre chaude du thème sombre.
        for (card in listOf(Color(0xFFFFFDF9), Color(0xFF211D19))) {
            for (hue in 0 until 360 step 5) {
                val accent = coverAccent(hue.toFloat(), card)
                assertTrue("teinte $hue sur $card : ${contrast(accent, card)}", contrast(accent, card) >= 4.5f)
            }
        }
    }

    @Test
    fun uneTeinteDejaLisibleGardeSaCouleur() {
        val bleu = coverAccent(200f, Color(0xFFFFFDF9))
        assertTrue("$bleu", bleu.blue > bleu.red)
    }
}

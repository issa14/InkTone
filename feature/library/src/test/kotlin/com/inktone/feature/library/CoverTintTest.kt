package com.inktone.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTintTest {

    private fun cover(vararg parts: Pair<Long, Int>) =
        parts.flatMap { (color, count) -> List(count) { color.toInt() } }.toIntArray()

    private fun rgb(color: Int) = Triple(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF)

    @Test
    fun unTitreBleuSurPapierBlancDonneUnHaloBleu() {
        val tint = dominantTint(cover(0xFFFFFFFF to 900, 0xFF1C6FA8 to 100))
        assertNotNull(tint)
        val (r, g, b) = rgb(tint!!)
        assertTrue("$r $g $b", b > g && g > r)
    }

    @Test
    fun uneCouvertureSansCouleurNaPasDeHalo() {
        assertNull(dominantTint(cover(0xFFFFFFFF to 500, 0xFF000000 to 300, 0xFF808080 to 200)))
        assertNull(dominantTint(IntArray(0)))
    }

    @Test
    fun lesRougesDePartEtDAutreDuZeroRestentRouges() {
        val (r, g, b) = rgb(dominantTint(cover(0xFFE0102A to 500, 0xFFE02A10 to 500))!!)
        assertTrue("$r $g $b", r > g && r > b)
    }

    @Test
    fun uneCouvertureSombreDonneLaMemeClarteQuUneVive() {
        val sombre = rgb(dominantTint(cover(0xFF400000 to 100))!!)
        val vive = rgb(dominantTint(cover(0xFFFF0000 to 100))!!)
        assertEquals(vive, sombre)
    }
}

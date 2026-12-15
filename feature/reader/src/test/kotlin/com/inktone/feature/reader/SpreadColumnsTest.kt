package com.inktone.feature.reader

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class SpreadColumnsTest {

    private val density = Density(density = 2f)

    @Test
    fun `le mode Pages en paysage ouvre une double page`() {
        assertEquals(2, spreadColumnsFor(ReadingMode.PAGED, widthPx = 1700, heightPx = 780, density = density))
    }

    @Test
    fun `en portrait, en defilement ou sur un ecran etroit, une seule colonne`() {
        assertEquals(1, spreadColumnsFor(ReadingMode.PAGED, widthPx = 780, heightPx = 1700, density = density))
        assertEquals(1, spreadColumnsFor(ReadingMode.SCROLL, widthPx = 1700, heightPx = 780, density = density))
        assertEquals("demi-page de 290 dp", 1, spreadColumnsFor(ReadingMode.PAGED, widthPx = 1160, heightPx = 700, density = density))
    }
}

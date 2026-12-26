package com.inktone.feature.reader.rendering

import org.junit.Assert.assertEquals
import org.junit.Test

class TableLayoutTest {

    @Test
    fun `des colonnes qui tiennent gardent leur largeur naturelle`() {
        assertEquals(listOf(40f, 60f), distributeColumnWidths(listOf(10f, 20f), listOf(40f, 60f), available = 300f, overflowLimit = 0f))
    }

    @Test
    fun `la place restante va aux colonnes qui gagnent le plus a s'elargir`() {
        val widths = distributeColumnWidths(listOf(10f, 20f), listOf(20f, 220f), available = 130f, overflowLimit = 0f)
        assertEquals(130f, widths.sum(), 0.01f)
        // 100 px à partager : 10 de manque pour la première, 200 pour la seconde.
        assertEquals(10f + 100f * 10f / 210f, widths[0], 0.01f)
    }

    @Test
    fun `des colonnes trop larges meme au plus etroit debordent sans couper leurs mots`() {
        assertEquals(listOf(60f, 150f, 80f), distributeColumnWidths(listOf(50f, 150f, 10f), listOf(60f, 300f, 200f), available = 100f, overflowLimit = 80f))
        assertEquals(true, TableColumns(listOf(0f, 70f), listOf(60f, 150f), visibleWidth = 100f).isCut)
    }

    @Test
    fun `en grand, une colonne garde sa largeur naturelle, bornee sauf pour un mot plus long`() {
        assertEquals(listOf(40f, 100f, 130f), naturalColumnWidths(listOf(10f, 20f, 130f), listOf(40f, 900f, 200f), limit = 100f))
    }

    @Test
    fun `une cellule fusionnee couvre ses colonnes et leur ecart`() {
        val columns = TableColumns(starts = listOf(0f, 50f, 120f), widths = listOf(40f, 60f, 30f))
        val cell = com.inktone.domain.model.TableCell(start = 0, end = 1, column = 1, columnSpan = 2)
        assertEquals(50f, columns.cellStart(cell))
        assertEquals(100f, columns.cellWidth(cell))
        assertEquals(150f, columns.totalWidth)
    }

    @Test
    fun `le filet s'interrompt sous les colonnes qu'une cellule fusionnee continue`() {
        val columns = TableColumns(starts = listOf(0f, 50f, 120f), widths = listOf(40f, 60f, 30f))
        assertEquals(listOf(0f..40f, 120f..150f), columns.spansOf(listOf(0..0, 2..2), rtl = false))
        assertEquals("de droite a gauche, la premiere colonne est a droite", listOf(110f..150f), columns.spansOf(listOf(0..0), rtl = true))
    }
}

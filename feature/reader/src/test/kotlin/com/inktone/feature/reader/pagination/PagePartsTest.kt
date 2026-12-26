package com.inktone.feature.reader.pagination

import org.junit.Assert.assertEquals
import org.junit.Test

class PagePartsTest {

    private fun row(range: IntRange) = MeasuredTableRow(range, emptyList(), heightPx = 10f, paddingPx = 1f, widthPx = 100f, isFirstRow = false)

    @Test
    fun `une page sans tableau reste une seule partie de texte`() {
        assertEquals(listOf(PagePart.Text(0..9)), pageParts(0..9, emptyList(), "abcdefghij"))
    }

    @Test
    fun `les rangees decoupent le texte, sans leurs separateurs`() {
        val text = "Avant\nA B\nC D\nApres"
        val first = row(6..8)
        val second = row(10..12)
        assertEquals(
            listOf(PagePart.Text(0..4), PagePart.Row(first), PagePart.Row(second), PagePart.Text(14..18)),
            pageParts(0..18, listOf(first, second), text),
        )
    }

    @Test
    fun `un paragraphe en retrait de fin est une partie a sa largeur, coupee par la page`() {
        val text = "Avant\nCitation longue\nApres"
        val narrowed = NarrowedBlock(6..20, endIndentPx = 40, endOnLeft = false)
        assertEquals(
            listOf(PagePart.Text(0..4), PagePart.Text(6..20, narrowed), PagePart.Text(22..26)),
            pageParts(0..26, emptyList(), text, listOf(narrowed)),
        )
        assertEquals(
            "la page commence au milieu du paragraphe",
            listOf(PagePart.Text(10..20, narrowed), PagePart.Text(22..26)),
            pageParts(10..26, emptyList(), text, listOf(narrowed)),
        )
    }

    @Test
    fun `un separateur qui porte un espace le garde, sauf au bord de la page`() {
        val invisible = ChapterTextMeasurer.PARAGRAPH_SEPARATOR_INVISIBLE
        val text = "Avant${invisible}A B${invisible}Apres"
        val only = row(6..8)
        val spaces = mapOf(5 to 12f, 9 to 7f)
        assertEquals(
            listOf(PagePart.Text(0..4), PagePart.Gap(12f), PagePart.Row(only), PagePart.Gap(7f), PagePart.Text(10..14)),
            pageParts(0..14, listOf(only), text, spaces = spaces),
        )
        assertEquals(listOf(PagePart.Row(only)), pageParts(5..9, listOf(only), text, spaces = spaces))
    }

    @Test
    fun `une rangee hors de la page est ignoree`() {
        val text = "A B\nSuite"
        assertEquals(listOf(PagePart.Text(4..8)), pageParts(4..8, listOf(row(0..2)), text))
    }
}

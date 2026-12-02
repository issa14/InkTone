package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Viewport 1000 × 2000, pages de 1000 × 1500 (ratio 2/3) séparées de 20. */
class ContinuousPositionTest {

    private val aspects = mutableMapOf<Int, Float>()
    private val layout = ContinuousLayout(Size(1_000f, 2_000f), pageCount = 10, gap = 20f) { aspects[it] ?: (2f / 3f) }

    private fun at(page: Int, offset: Float = 0f, scale: Float = 1f) = ContinuousPosition(page, offset, scale)

    @Test
    fun `le defilement passe d'une page a la suivante`() {
        val moved = at(0).panned(Offset(0f, -1_600f), layout)
        assertEquals(1, moved.page)
        assertEquals(80f, moved.offset, 0.01f)
        val back = at(1, 0f).panned(Offset(0f, 20f), layout)
        assertEquals(0, back.page)
        assertEquals(1_500f, back.offset, 0.01f)
    }

    @Test
    fun `on ne remonte pas avant la premiere page ni ne descend apres la derniere`() {
        assertEquals(at(0), at(0).panned(Offset(0f, 500f), layout))
        val end = at(5).panned(Offset(0f, -99_999f), layout)
        // Bas de la page 9 au bas du viewport : 10 pages de 1500 et 9 intervalles, moins 2000.
        val top = end.page * 1_520f + end.offset
        assertEquals(10 * 1_500f + 9 * 20f - 2_000f, top, 0.5f)
    }

    @Test
    fun `une hauteur qui change plus haut ne deplace pas la vue`() {
        val position = at(4, 300f)
        val before = position.visiblePages(layout).first()
        aspects[1] = 0.5f
        assertEquals(before, position.visiblePages(layout).first())
    }

    @Test
    fun `le zoom garde le point pince sous les doigts`() {
        val focus = Offset(300f, 800f)
        val zoomed = at(2, 100f).zoomed(2f, focus, Offset.Zero, layout)
        assertEquals(2f, zoomed.scale, 0f)
        // Le point du document sous le doigt : avant (page 2, 100 + 800) ; après, recalculé.
        assertEquals(900f, zoomed.page * 1_520f + zoomed.offset + focus.y / 2f - 2 * 1_520f, 0.5f)
        val documentX = (focus.x - 500f - zoomed.offsetX) / 2f + 500f
        assertEquals(300f, documentX, 0.5f)
    }

    @Test
    fun `le zoom est garde d'une page a l'autre`() {
        val zoomed = at(2).zoomed(3f, Offset(500f, 1_000f), Offset.Zero, layout)
        val scrolled = zoomed.panned(Offset(0f, -10_000f), layout)
        assertEquals(3f, scrolled.scale, 0f)
        assertTrue(scrolled.page > zoomed.page)
    }

    @Test
    fun `le deplacement lateral est borne par la largeur zoomee`() {
        val zoomed = at(0, scale = 2f).panned(Offset(9_999f, 0f), layout)
        assertEquals(500f, zoomed.offsetX, 0.01f)
        assertEquals(0f, at(0).panned(Offset(300f, 0f), layout).offsetX, 0f)
    }

    @Test
    fun `les pages visibles s'empilent avec leur intervalle`() {
        val pages = at(3, 1_000f).visiblePages(layout)
        assertEquals(listOf(3, 4), pages.map { it.index })
        assertEquals(-1_000f, pages[0].rect.top, 0.01f)
        assertEquals(520f, pages[1].rect.top, 0.01f)
    }

    @Test
    fun `la page lue est celle du tiers haut et sa progression va de 0 a 1`() {
        assertEquals(3, at(3, 0f).readingPage(layout))
        assertEquals(0.444f, at(3, 0f).readingProgress(layout), 0.01f)
        assertEquals(4, at(3, 1_000f).readingPage(layout))
    }

    @Test
    fun `aller a une page la met en haut`() {
        val position = at(0).at(6, 0.5f, layout)
        assertEquals(6, position.page)
        assertEquals(750f, position.offset, 0.01f)
    }

    @Test
    fun `le double appui zoome puis revient a la largeur`() {
        val zoomed = at(1).doubleTapTarget(Offset(500f, 500f), layout)
        assertEquals(DOUBLE_TAP_SCALE, zoomed.scale, 0f)
        assertEquals(1f, zoomed.doubleTapTarget(Offset(500f, 500f), layout).scale, 0f)
    }
}

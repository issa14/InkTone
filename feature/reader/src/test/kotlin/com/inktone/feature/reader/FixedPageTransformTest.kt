package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedPageTransformTest {

    private val viewport = Size(1_000f, 2_000f)
    private val fitted = fittedPageSize(pageAspect = 0.8f, viewport = viewport)
    private val center = Offset(500f, 1_000f)

    private fun zoomed(scale: Float, at: Offset = center) =
        FixedPageTransform().zoomedBy(scale, at, Offset.Zero, fitted, viewport)

    @Test
    fun `la page entiere tient dans le viewport dans les deux orientations`() {
        assertEquals(Size(1_000f, 1_250f), fitted)
        assertEquals(Size(800f, 1_000f), fittedPageSize(0.8f, Size(2_000f, 1_000f)))
        assertEquals(Size.Zero, fittedPageSize(0f, viewport))
    }

    @Test
    fun `le point pince reste sous les doigts`() {
        val focus = Offset(300f, 1_000f)
        val result = zoomed(3f, focus)
        // Point de la page sous le centroide, avant puis apres.
        val before = focus - center
        val after = (focus - center - result.offset) / result.scale
        assertEquals(before.x, after.x, 0.01f)
        assertEquals(before.y, after.y, 0.01f)
    }

    @Test
    fun `le deplacement est borne par la page et non par le viewport`() {
        val far = zoomed(2f).copy(offset = Offset(9_999f, -9_999f)).bounded(fitted, viewport)
        assertEquals(500f, far.offset.x, 0.01f)
        assertEquals(-250f, far.offset.y, 0.01f)
    }

    @Test
    fun `un axe ou la page tient reste centre`() {
        assertEquals(0f, zoomed(1.5f, Offset(500f, 1_500f)).offset.y, 0.01f)
    }

    @Test
    fun `le zoom reste entre la page entiere et le maximum`() {
        assertEquals(MAX_PAGE_SCALE, zoomed(50f).scale, 0f)
        assertEquals(FixedPageTransform(), zoomed(2f).zoomedBy(0.01f, center, Offset.Zero, fitted, viewport))
    }

    @Test
    fun `le double appui zoome puis rend la page entiere`() {
        val first = FixedPageTransform().doubleTapTarget(center, fitted, viewport)
        assertEquals(DOUBLE_TAP_SCALE, first.scale, 0.01f)
        assertEquals(FixedPageTransform(), first.doubleTapTarget(center, fitted, viewport))
    }

    @Test
    fun `en paysage le double appui remplit la largeur`() {
        val landscape = Size(2_000f, 1_000f)
        val page = fittedPageSize(0.8f, landscape)
        assertEquals(2.5f, FixedPageTransform().doubleTapTarget(Offset(0f, 0f), page, landscape).scale, 0.01f)
        val wide = fittedPageSize(1.25f, landscape)
        assertEquals(1.6f, FixedPageTransform().doubleTapTarget(Offset(0f, 0f), wide, landscape).scale, 0.01f)
    }

    @Test
    fun `un glissement contre le bord revient au pager, l'autre sens non`() {
        val atLeftEdge = zoomed(2f).copy(offset = Offset(500f, 0f))
        assertTrue(atLeftEdge.isAtEdgeFor(dragX = 10f, fitted, viewport))
        assertFalse(atLeftEdge.isAtEdgeFor(dragX = -10f, fitted, viewport))
    }

    @Test
    fun `la progression verticale va de 0 en haut a 1 en bas`() {
        val zoomed = zoomed(2f)
        assertEquals(0f, zoomed.copy(offset = Offset(0f, 250f)).verticalProgress(fitted, viewport), 0.01f)
        assertEquals(1f, zoomed.copy(offset = Offset(0f, -250f)).verticalProgress(fitted, viewport), 0.01f)
        assertEquals(0f, FixedPageTransform().verticalProgress(fitted, viewport), 0f)
    }

    @Test
    fun `le rendu HD est plafonne en pixels`() {
        assertEquals(1_500, detailRenderWidth(1.5f, fitted))
        val width = detailRenderWidth(5f, fitted)
        assertTrue(width.toLong() * (width / 0.8f).toLong() <= 12_010_000L)
    }
}

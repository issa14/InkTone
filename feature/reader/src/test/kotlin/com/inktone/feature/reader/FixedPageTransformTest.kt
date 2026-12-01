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
    fun `la region visible garde la meme taille a tout zoom`() {
        listOf(3f, 5f, 8f).forEach { scale ->
            val region = checkNotNull(zoomed(scale).visibleRegion(fitted, viewport, margin = 0f))
            assertEquals((1_000 * scale).toInt(), region.pageWidthPx)
            assertEquals(1_000f, region.widthPx.toFloat(), 1f)
            assertEquals(2_000f, region.heightPx.toFloat(), 1f)
        }
    }

    @Test
    fun `la region visible suit le deplacement et reste dans la page`() {
        val topLeft = zoomed(4f).copy(offset = Offset(9_999f, 9_999f)).bounded(fitted, viewport)
        val region = checkNotNull(topLeft.visibleRegion(fitted, viewport))
        assertEquals(0, region.left)
        assertEquals(0, region.top)
        val bottomRight = zoomed(4f).copy(offset = Offset(-9_999f, -9_999f)).bounded(fitted, viewport)
        val last = checkNotNull(bottomRight.visibleRegion(fitted, viewport))
        assertEquals(last.pageWidthPx, last.left + last.widthPx)
        assertEquals(last.pageHeightPx, last.top + last.heightPx)
    }

    @Test
    fun `la marge dispense de rendre apres un petit deplacement, pas apres un grand`() {
        val start = zoomed(4f)
        val rendered = checkNotNull(start.visibleRegion(fitted, viewport))
        fun visibleAfter(dx: Float) =
            checkNotNull(start.copy(offset = Offset(dx, 0f)).visibleRegion(fitted, viewport, margin = 0f))
        assertTrue(rendered.covers(visibleAfter(100f)))
        assertFalse(rendered.covers(visibleAfter(400f)))
    }

    @Test
    fun `un rendu a un autre zoom ne dispense pas de rendre`() {
        val rendered = checkNotNull(zoomed(4f).visibleRegion(fitted, viewport))
        assertFalse(rendered.covers(checkNotNull(zoomed(5f).visibleRegion(fitted, viewport, margin = 0f))))
    }
}

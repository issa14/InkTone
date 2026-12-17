package com.inktone.feature.reader

import com.inktone.domain.model.PageTapZones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagedChapterTapZoneTest {

    private fun delta(x: Float, y: Float = 500f, zones: PageTapZones = PageTapZones.EDGES, rightToLeft: Boolean = false) =
        pageTurnDeltaAtTap(x, y, 1_000f, 2_000f, zones, rightToLeft)

    @Test
    fun `les bords font tourner la page et le centre garde le HUD`() {
        assertEquals(-1, delta(199f))
        assertNull(delta(200f))
        assertNull(delta(799f))
        assertEquals(1, delta(800f))
    }

    @Test
    fun `une coordonnee absente ou hors largeur ne tourne pas la page`() {
        assertNull(delta(-1f))
        assertNull(delta(1_001f))
        assertNull(pageTurnDeltaAtTap(1f, 1f, 0f, 0f))
    }

    @Test
    fun `dans un livre de droite a gauche, le bord gauche avance`() {
        assertEquals(1, delta(100f, rightToLeft = true))
        assertEquals(-1, delta(900f, rightToLeft = true))
        assertNull(delta(500f, rightToLeft = true))
    }

    @Test
    fun `les bords larges prennent un tiers de chaque cote`() {
        assertEquals(-1, delta(330f, zones = PageTapZones.WIDE_EDGES))
        assertNull(delta(340f, zones = PageTapZones.WIDE_EDGES))
        assertNull(delta(660f, zones = PageTapZones.WIDE_EDGES))
        assertEquals(1, delta(670f, zones = PageTapZones.WIDE_EDGES))
    }

    @Test
    fun `a une main, le bord gauche recule, le reste avance et le haut ouvre le menu`() {
        assertEquals(-1, delta(199f, zones = PageTapZones.ONE_HANDED))
        assertEquals(1, delta(200f, zones = PageTapZones.ONE_HANDED))
        assertEquals(1, delta(500f, zones = PageTapZones.ONE_HANDED))
        assertNull(delta(500f, y = 299f, zones = PageTapZones.ONE_HANDED))
        assertNull(delta(100f, y = 0f, zones = PageTapZones.ONE_HANDED))
        assertEquals(1, delta(500f, y = 301f, zones = PageTapZones.ONE_HANDED))
    }

    @Test
    fun `a une main dans un livre de droite a gauche, le bord droit recule`() {
        assertEquals(-1, delta(900f, zones = PageTapZones.ONE_HANDED, rightToLeft = true))
        assertEquals(1, delta(100f, zones = PageTapZones.ONE_HANDED, rightToLeft = true))
    }

    @Test
    fun `a une main, un surlignage au centre reste ouvrable`() {
        assertNull(delta(500f, zones = PageTapZones.ONE_HANDED.overAnnotation()))
        assertEquals(-1, delta(100f, zones = PageTapZones.ONE_HANDED.overAnnotation()))
    }
}

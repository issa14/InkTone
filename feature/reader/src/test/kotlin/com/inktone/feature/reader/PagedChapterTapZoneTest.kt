package com.inktone.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagedChapterTapZoneTest {

    @Test
    fun `les bords font tourner la page et le centre garde le HUD`() {
        assertEquals(-1, pageTurnDeltaAtTap(199f, 1_000f))
        assertNull(pageTurnDeltaAtTap(200f, 1_000f))
        assertNull(pageTurnDeltaAtTap(799f, 1_000f))
        assertEquals(1, pageTurnDeltaAtTap(800f, 1_000f))
    }

    @Test
    fun `une coordonnee absente ou hors largeur ne tourne pas la page`() {
        assertNull(pageTurnDeltaAtTap(-1f, 1_000f))
        assertNull(pageTurnDeltaAtTap(1_001f, 1_000f))
        assertNull(pageTurnDeltaAtTap(1f, 0f))
    }

    @Test
    fun `dans un livre de droite a gauche, le bord gauche avance`() {
        assertEquals(1, pageTurnDeltaAtTap(100f, 1_000f, rightToLeft = true))
        assertEquals(-1, pageTurnDeltaAtTap(900f, 1_000f, rightToLeft = true))
        assertNull(pageTurnDeltaAtTap(500f, 1_000f, rightToLeft = true))
    }
}

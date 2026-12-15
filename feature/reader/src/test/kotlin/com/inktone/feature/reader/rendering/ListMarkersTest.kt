package com.inktone.feature.reader.rendering

import com.inktone.domain.model.ListMarker
import com.inktone.domain.model.ListMarkerStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class ListMarkersTest {

    @Test
    fun `les puces changent de forme selon le style`() {
        assertEquals(
            listOf("•", "◦", "▪"),
            listOf(ListMarkerStyle.DISC, ListMarkerStyle.CIRCLE, ListMarkerStyle.SQUARE).map { listMarkerLabel(ListMarker(it)) },
        )
    }

    @Test
    fun `les numeros s'ecrivent en chiffres, lettres ou romains suivis d'un point`() {
        assertEquals("12.", listMarkerLabel(ListMarker(ListMarkerStyle.DECIMAL, 12)))
        assertEquals("c.", listMarkerLabel(ListMarker(ListMarkerStyle.LOWER_ALPHA, 3)))
        assertEquals("AB.", listMarkerLabel(ListMarker(ListMarkerStyle.UPPER_ALPHA, 28)))
        assertEquals("xiv.", listMarkerLabel(ListMarker(ListMarkerStyle.LOWER_ROMAN, 14)))
        assertEquals("MCMXCIX.", listMarkerLabel(ListMarker(ListMarkerStyle.UPPER_ROMAN, 1999)))
    }

    @Test
    fun `un rang hors de portee d'un style s'ecrit en chiffres`() {
        assertEquals("0.", listMarkerLabel(ListMarker(ListMarkerStyle.LOWER_ALPHA, 0)))
        assertEquals("-2.", listMarkerLabel(ListMarker(ListMarkerStyle.UPPER_ROMAN, -2)))
        assertEquals("4000.", listMarkerLabel(ListMarker(ListMarkerStyle.LOWER_ROMAN, 4000)))
    }

    @Test
    fun `la marque precede le debut du texte, a sa droite de droite a gauche`() {
        assertEquals(20f, listMarkerLeft(edge = 40f, gap = 8f, width = 12f, rtl = false))
        assertEquals(48f, listMarkerLeft(edge = 40f, gap = 8f, width = 12f, rtl = true))
    }
}

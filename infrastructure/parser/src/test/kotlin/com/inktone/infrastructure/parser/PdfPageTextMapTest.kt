package com.inktone.infrastructure.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfPageTextMapTest {

    // Texte « ab cd\nef » ; brut : a=0 b=1 (2 : coupure retirée) c=3 d=4, saut, e=10 f=11.
    private val map = PdfPageTextMap(intArrayOf(0, 1, -1, 3, 4, -1, 10, 11), rawCount = 30)

    @Test
    fun `un caractere brut retrouve son offset, ou le plus proche`() {
        assertEquals(0, map.offsetOf(0))
        assertEquals(3, map.offsetOf(3))
        assertEquals(3, map.offsetOf(2))
        assertEquals(6, map.offsetOf(10))
        assertNull(map.offsetOf(-1))
        assertEquals("le plus proche, à trois caractères", 6, map.offsetOf(7))
        assertNull("loin de tout texte", map.offsetOf(20))
        assertNull(map.offsetOf(40))
    }

    @Test
    fun `une plage donne ses suites de caracteres bruts`() {
        assertEquals(listOf(0..4), map.rawRuns(0, 5))
        assertEquals(listOf(3..4, 10..11), map.rawRuns(3, 8))
        assertEquals(emptyList<IntRange>(), map.rawRuns(5, 6))
    }
}

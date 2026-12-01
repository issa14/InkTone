package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FixedPageRegionTest {

    @Test
    fun `une region vide ou hors de la page est refusee`() {
        assertThrows(IllegalArgumentException::class.java) { FixedPageRegion(100, 100, 0, 0, 0, 10) }
        assertThrows(IllegalArgumentException::class.java) { FixedPageRegion(100, 100, -1, 0, 10, 10) }
        assertThrows(IllegalArgumentException::class.java) { FixedPageRegion(100, 100, 95, 0, 10, 10) }
    }

    @Test
    fun `la page entiere compte quatre octets par pixel`() {
        assertEquals(800, FixedPageRegion.wholePage(10, 20).byteCount)
    }

    @Test
    fun `une taille de page nulle est refusee`() {
        assertThrows(IllegalArgumentException::class.java) { FixedPageSize(0, 10) }
        assertEquals(0.5f, FixedPageSize(100, 200).aspect, 0f)
    }
}

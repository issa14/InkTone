package com.inktone.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class PageSpreadsTest {

    @Test
    fun `la couverture est seule puis les pages vont deux a deux`() {
        val spreads = PageSpreads(pageCount = 6, spreads = true)
        assertEquals(4, spreads.count)
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4), listOf(5)), (0 until spreads.count).map(spreads::pagesOf))
    }

    @Test
    fun `chaque page retrouve sa planche`() {
        val spreads = PageSpreads(pageCount = 7, spreads = true)
        assertEquals(listOf(0, 1, 1, 2, 2, 3, 3), (0 until 7).map(spreads::spreadOf))
        assertEquals(4, spreads.count)
        (0 until 7).forEach { page -> assertEquals(true, page in spreads.pagesOf(spreads.spreadOf(page))) }
    }

    @Test
    fun `sans double page une page par planche`() {
        val single = PageSpreads(pageCount = 5, spreads = false)
        assertEquals(5, single.count)
        assertEquals(listOf(3), single.pagesOf(3))
        assertEquals(3, single.spreadOf(3))
        assertEquals(1, PageSpreads(pageCount = 1, spreads = true).count)
    }
}

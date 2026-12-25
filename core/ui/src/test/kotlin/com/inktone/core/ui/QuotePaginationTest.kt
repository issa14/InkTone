package com.inktone.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lignes de 10 ; la première carte en tient 4, une carte pleine 6, la dernière 3. */
class QuotePaginationTest {

    private fun paginate(count: Int, blank: Set<Int> = emptySet(), maxPages: Int = 10) = paginateQuote(
        lineHeights = List(count) { 10 },
        isBlank = { it in blank },
        firstHeight = 40,
        middleHeight = 60,
        lastHeight = 30,
        maxPages = maxPages,
    )

    @Test
    fun `aucune ligne n'est perdue ni répétée`() {
        for (count in 2..80) {
            val pagination = paginate(count, maxPages = 100)
            val lines = pagination.pages.flatMap { it.first..it.last }
            assertEquals("$count lignes", (0 until count).toList(), lines)
        }
    }

    @Test
    fun `la dernière carte laisse la place du pied et garde deux lignes`() {
        for (count in 5..80) {
            val last = paginate(count, maxPages = 100).pages.last()
            assertTrue("$count lignes", last.last - last.first + 1 in 2..3)
        }
    }

    @Test
    fun `une carte ne commence ni ne finit sur une ligne vide`() {
        val pagination = paginate(12, blank = setOf(3, 4, 8))

        pagination.pages.forEach {
            assertTrue(it.first !in setOf(3, 4, 8))
            assertTrue(it.last !in setOf(3, 4, 8))
        }
    }

    @Test
    fun `au-delà du nombre de cartes permis le passage est coupé`() {
        val pagination = paginate(100, maxPages = 3)

        assertEquals(3, pagination.pages.size)
        assertTrue(pagination.truncated)
    }
}

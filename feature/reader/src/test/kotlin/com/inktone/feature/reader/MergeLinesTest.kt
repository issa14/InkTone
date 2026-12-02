package com.inktone.feature.reader

import com.inktone.domain.model.PageArea
import org.junit.Assert.assertEquals
import org.junit.Test

class MergeLinesTest {

    @Test
    fun `les mots d'une meme ligne forment un seul rectangle, sans trou entre eux`() {
        val words = listOf(
            PageArea(0.10f, 0.20f, 0.18f, 0.23f),
            PageArea(0.20f, 0.201f, 0.30f, 0.231f),
            PageArea(0.32f, 0.199f, 0.45f, 0.229f),
            PageArea(0.10f, 0.25f, 0.40f, 0.28f),
        )
        assertEquals(
            listOf(PageArea(0.10f, 0.199f, 0.45f, 0.231f), PageArea(0.10f, 0.25f, 0.40f, 0.28f)),
            mergeLines(words),
        )
    }

    @Test
    fun `deux lignes qui se touchent restent separees`() {
        val lines = listOf(PageArea(0f, 0.20f, 1f, 0.23f), PageArea(0f, 0.225f, 1f, 0.255f))
        assertEquals(lines, mergeLines(lines))
    }
}

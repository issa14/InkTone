package com.inktone.infrastructure.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class CtcTextTokensTest {

    private val symbols = listOf("<blk>", "▁", "f", "3", "2")
    private val table = TokenTable(
        sym2id = symbols.withIndex().associate { (i, s) -> s to i },
        id2sym = symbols.withIndex().associate { (i, s) -> i to s },
        blankId = 0,
    )

    @Test
    fun `l'espace d'une image en ligne se lit comme une espace`() {
        assertEquals(textToTokenIds("2 f3", table), textToTokenIds("2 \u2007 f3", table))
    }
}

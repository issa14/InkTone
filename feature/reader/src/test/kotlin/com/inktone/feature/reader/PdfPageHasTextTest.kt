package com.inktone.feature.reader

import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.Sentence
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageHasTextTest {

    private fun page(index: Int, hasText: Boolean) = Chapter(
        index = index, href = "page-$index", title = null,
        content = ChapterContent.Rich(blocks = emptyList()),
        sentences = if (hasText) listOf(Sentence(0, "Texte.", 0, 6, blockIndex = 0)) else emptyList(),
    )

    private fun state(vararg hasText: Boolean, textless: Set<Int> = emptySet()) = ReaderUiState(
        chapters = hasText.mapIndexed { index, value -> page(index, value) },
        textlessPdfPages = textless,
    )

    @Test
    fun `une page pas encore chargee est presumee textuelle`() {
        assertTrue(state(true, false, false).pdfPageHasText(2))
    }

    @Test
    fun `la couverture sans texte reste une image`() {
        val state = state(false, true, true)
        assertFalse(state.pdfPageHasText(0))
        assertTrue(state.pdfPageHasText(1))
    }

    @Test
    fun `une page chargee sans texte reste une image`() {
        assertFalse(state(true, false, true, textless = setOf(1)).pdfPageHasText(1))
    }

    @Test
    fun `un document scanne n'a aucune page textuelle`() {
        assertFalse(state(false, false).pdfPageHasText(1))
    }
}

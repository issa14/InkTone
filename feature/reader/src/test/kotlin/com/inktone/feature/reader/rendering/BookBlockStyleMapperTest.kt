package com.inktone.feature.reader.rendering

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.em
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import org.junit.Assert.assertEquals
import org.junit.Test

class BookBlockStyleMapperTest {

    @Test
    fun `la casse du css change l'affichage sans changer la longueur du texte`() {
        val text = StyledText(
            "un mot. deux mots. TROIS",
            listOf(
                Span(SpanStyles.UPPERCASE, 0, 6),
                Span(SpanStyles.CAPITALIZE, 8, 18),
                Span(SpanStyles.LOWERCASE, 19, 24),
            ),
        )
        val shown = BookBlockStyleMapper.displayText(text)
        assertEquals("UN MOT. Deux Mots. trois", shown)
        assertEquals(text.plainText.length, shown.length)
    }

    @Test
    fun `les petites capitales mettent les minuscules en capitales plus petites`() {
        val text = StyledText("Le Roi dit", listOf(Span(SpanStyles.SMALL_CAPS, 0, 6)))
        val built = BookBlockStyleMapper.buildAnnotatedString(text)
        assertEquals("LE ROI dit", built.text)
        val reduced = built.spanStyles.filter { it.item.fontSize == 0.8f.em }.map { it.start until it.end }
        assertEquals(listOf(1 until 2, 4 until 6), reduced)
    }

    @Test
    fun `le code s'affiche en chasse fixe`() {
        assertEquals(FontFamily.Monospace, BookBlockStyleMapper.spanStyleFor(SpanStyles.MONOSPACE).fontFamily)
    }

    @Test
    fun `le retrait de fin se resout a la largeur et laisse sa place au texte`() {
        fun block(endEm: Float = 0f, endFraction: Float = 0f, startEm: Float = 0f) = BookBlock.ParagraphBlock(
            StyledText.plain("Un"), 0..1, startIndentEm = startEm, endIndentEm = endEm, endIndentFraction = endFraction,
        )
        assertEquals(3f, BookBlockStyleMapper.endIndentFor(block(endEm = 1f, endFraction = 0.1f), columnWidthEm = 20f), 0.001f)
        assertEquals("60 % de 20 em, moins le retrait de debut", 6f, BookBlockStyleMapper.endIndentFor(block(endEm = 10f, startEm = 6f), 20f), 0.001f)
        assertEquals(0f, BookBlockStyleMapper.endIndentFor(block(), 20f), 0f)
    }
}

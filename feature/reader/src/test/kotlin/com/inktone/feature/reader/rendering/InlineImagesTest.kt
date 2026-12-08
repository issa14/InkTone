package com.inktone.feature.reader.rendering

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.InlineImage
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import org.junit.Assert.assertEquals
import org.junit.Test

class InlineImagesTest {

    private val text = "2 ${StyledText.IMAGE_PLACEHOLDER} f3! 2...${StyledText.IMAGE_PLACEHOLDER} f6"
    private val images = listOf(InlineImage(2, "n.jpg"), InlineImage(12, "q.jpg"))

    @Test
    fun `le texte construit garde les offsets du texte lu`() {
        val built = BookBlockStyleMapper.buildAnnotatedString(StyledText(text, inlineImages = images))

        assertEquals(text, built.text)
    }

    @Test
    fun `chaque image est annotee sur son caractere, y compris dans un span`() {
        val styled = StyledText(text, spans = listOf(Span(SpanStyles.STRONG, 0, 6)), inlineImages = images)
        val built = BookBlockStyleMapper.buildAnnotatedString(styled)

        val annotations = built.getStringAnnotations(INLINE_IMAGE_TAG, 0, built.length)
        assertEquals(listOf(2 to "n.jpg", 12 to "q.jpg"), annotations.map { it.start to it.item })
        assertEquals(listOf(3, 13), annotations.map { it.end })
    }

    @Test
    fun `un paragraphe a images en ligne n'est pas justifie`() {
        val base = TextStyle(textAlign = TextAlign.Justify)
        val withImages = BookBlock.ParagraphBlock(StyledText(text, inlineImages = images), 0 until text.length)
        val plain = BookBlock.ParagraphBlock(StyledText.plain("Texte."), 0 until 6)

        assertEquals(TextAlign.Start, BookBlockStyleMapper.textStyleFor(withImages, base).textAlign)
        assertEquals(TextAlign.Justify, BookBlockStyleMapper.textStyleFor(plain, base).textAlign)
    }

    @Test
    fun `une plage sans image est recopiee telle quelle`() {
        val built = buildAnnotatedString { appendWithInlineImages(text, 4, 9, images) }

        assertEquals(text.substring(4, 9), built.text)
        assertEquals(0, built.getStringAnnotations(INLINE_IMAGE_TAG, 0, built.length).size)
    }
}

package com.inktone.feature.reader.rendering

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import com.inktone.feature.reader.pagination.paginationStyleKeyFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookFontsTest {

    private val text = StyledText(
        "Livre et code",
        listOf(
            Span(SpanStyles.NONE, 0, 5, fontFamily = "garamond"),
            Span(SpanStyles.MONOSPACE, 9, 13, fontFamily = "garamond"),
        ),
    )

    @Test
    fun `un passage ecrit dans une police du livre la recoit, le code garde la chasse fixe`() {
        val fonts = BookFonts(mapOf("garamond" to FontFamily.Cursive))
        val styles = BookBlockStyleMapper.buildAnnotatedString(text, fonts).spanStyles
        assertEquals(FontFamily.Cursive, styles.single { it.start == 0 }.item.fontFamily)
        assertEquals(FontFamily.Monospace, styles.single { it.start == 9 }.item.fontFamily)
    }

    @Test
    fun `sans les polices du livre, le texte garde celle du lecteur`() {
        val styles = BookBlockStyleMapper.buildAnnotatedString(text).spanStyles
        assertTrue(styles.none { it.item.fontFamily == FontFamily.Cursive })
    }

    @Test
    fun `charger les polices du livre refait la pagination`() {
        val base = TextStyle()
        fun key(fonts: BookFonts) = paginationStyleKeyFrom(base, 18, 1080, 2000, 40, bookFonts = fonts)
        assertEquals(key(BookFonts.NONE), key(BookFonts(emptyMap())))
        assertNotEquals(key(BookFonts.NONE), key(BookFonts(mapOf("garamond" to FontFamily.Cursive))))
        assertEquals(BookFonts(mapOf("garamond" to FontFamily.Cursive)), BookFonts(mapOf("garamond" to FontFamily.Serif)))
    }
}

package com.inktone.feature.reader

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageColorsTest {

    private val sepiaPaper = Color(0xFFF4ECD8)
    private val sepiaInk = Color(0xFF3B2F22)
    private val nightPaper = Color(0xFF000000)
    private val nightInk = Color(0xFFE6E3DE)

    private fun FloatArray.applyTo(color: Color): List<Float> {
        val rgb = floatArrayOf(color.red * 255, color.green * 255, color.blue * 255)
        return (0..2).map { row ->
            val sum = (0..2).sumOf { (this[row * 5 + it] * rgb[it]).toDouble() } + this[row * 5 + 4]
            sum.toFloat().coerceIn(0f, 255f)
        }
    }

    private fun assertColor(expected: Color, actual: List<Float>) =
        listOf(expected.red, expected.green, expected.blue).zip(actual).forEach { (e, a) -> assertEquals(e * 255, a, 1f) }

    @Test
    fun `le papier prend le fond du theme et l'encre sa couleur de texte`() {
        val matrix = paperMatrix(sepiaPaper, sepiaInk)
        assertColor(sepiaPaper, matrix.applyTo(Color.White))
        assertColor(sepiaInk, matrix.applyTo(Color.Black))
    }

    @Test
    fun `la nuit echange papier et encre`() {
        val matrix = nightMatrix(nightPaper, nightInk)
        assertColor(nightPaper, matrix.applyTo(Color.White))
        assertColor(nightInk, matrix.applyTo(Color.Black))
    }

    @Test
    fun `la nuit garde la teinte dominante d'un schema colore`() {
        val matrix = nightMatrix(nightPaper, nightInk)
        val (red, green, blue) = matrix.applyTo(Color(0xFFC02020))
        assertTrue(red > green && red > blue)
        val (r2, g2, b2) = matrix.applyTo(Color(0xFF2040B0))
        assertTrue(b2 > r2 && b2 > g2)
    }

    @Test
    fun `une page scannee n'est inversee qu'a la demande`() {
        assertEquals(PdfPageRendition.ORIGINAL, pdfPageRendition(isDarkTheme = true, hasText = false, forceInversion = false))
        assertEquals(PdfPageRendition.NIGHT, pdfPageRendition(isDarkTheme = true, hasText = false, forceInversion = true))
        assertEquals(PdfPageRendition.NIGHT, pdfPageRendition(isDarkTheme = true, hasText = true, forceInversion = false))
    }

    @Test
    fun `un theme clair teinte la page sans l'inverser`() {
        assertEquals(PdfPageRendition.PAPER, pdfPageRendition(isDarkTheme = false, hasText = true, forceInversion = false))
        assertEquals(PdfPageRendition.PAPER, pdfPageRendition(isDarkTheme = false, hasText = true, forceInversion = true))
        assertEquals(PdfPageRendition.NIGHT, pdfPageRendition(isDarkTheme = false, hasText = false, forceInversion = true))
    }
}

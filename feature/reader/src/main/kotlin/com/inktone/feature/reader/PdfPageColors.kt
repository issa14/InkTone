package com.inktone.feature.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.inktone.domain.model.ReadingTheme

/** Traitement appliqué aux pixels d'une page PDF. */
internal enum class PdfPageRendition {
    /** Page telle quelle : une image scannée sur thème sombre. */
    ORIGINAL,

    /** Thème clair : le blanc prend la couleur du fond, le noir celle du texte. */
    PAPER,

    /** Thème sombre : luminance inversée, teintes conservées. */
    NIGHT,
}

/**
 * [hasText] : la page porte du texte ; une page scannée n'est inversée qu'à la
 * demande ([forceInversion]), un négatif de photo étant illisible.
 */
internal fun pdfPageRendition(isDarkTheme: Boolean, hasText: Boolean, forceInversion: Boolean): PdfPageRendition = when {
    isDarkTheme -> if (hasText || forceInversion) PdfPageRendition.NIGHT else PdfPageRendition.ORIGINAL
    !hasText && forceInversion -> PdfPageRendition.NIGHT
    else -> PdfPageRendition.PAPER
}

/** Filtre d'une page et couleurs de sa feuille, [paper] et [ink], une fois filtrée. */
internal data class PdfPageColors(val filter: ColorFilter?, val paper: Color, val ink: Color)

internal fun pdfPageColors(rendition: PdfPageRendition, theme: ReadingTheme): PdfPageColors {
    val background = ThemeColors.background(theme)
    val text = ThemeColors.text(theme)
    val isDark = isDarkBackground(theme.backgroundColorHex)
    return when (rendition) {
        PdfPageRendition.ORIGINAL -> PdfPageColors(null, Color.White, Color.Black)
        PdfPageRendition.PAPER -> PdfPageColors(
            ColorFilter.colorMatrix(ColorMatrix(paperMatrix(background, text))), background, text,
        )
        PdfPageRendition.NIGHT -> {
            // Inversion forcée sur thème clair : ses couleurs ne font pas une nuit.
            val paper = if (isDark) background else Color.Black
            val ink = if (isDark) text else Color.White
            PdfPageColors(ColorFilter.colorMatrix(ColorMatrix(nightMatrix(paper, ink))), paper, ink)
        }
    }
}

/** Blanc vers [paper], noir vers [ink], dégradé linéaire entre les deux par canal. */
internal fun paperMatrix(paper: Color, ink: Color): FloatArray =
    remap(IDENTITY, black = ink, white = paper)

/**
 * Inversion suivie d'une rotation de teinte de 180° : la luminance s'inverse,
 * un schéma rouge reste rouge. Puis blanc vers [paper], noir vers [ink].
 */
internal fun nightMatrix(paper: Color, ink: Color): FloatArray =
    remap(HUE_ROTATION_180, black = ink, white = paper, inverted = true)

/**
 * Compose une matrice RVB 3×3 de lignes de somme 1 (elle préserve les gris)
 * avec la mise à l'échelle entre les couleurs du noir et du blanc de la page.
 */
private fun remap(rgb: FloatArray, black: Color, white: Color, inverted: Boolean = false): FloatArray {
    val low = if (inverted) white else black
    val high = if (inverted) black else white
    val lows = floatArrayOf(low.red, low.green, low.blue)
    val highs = floatArrayOf(high.red, high.green, high.blue)
    val matrix = FloatArray(20)
    for (row in 0..2) {
        val span = highs[row] - lows[row]
        for (column in 0..2) {
            val value = rgb[row * 3 + column]
            matrix[row * 5 + column] = span * if (inverted) -value else value
        }
        matrix[row * 5 + 4] = 255f * (lows[row] + if (inverted) span else 0f)
    }
    matrix[18] = 1f
    return matrix
}

private val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

// hue-rotate(180deg) de la spécification CSS Filter Effects.
private val HUE_ROTATION_180 = floatArrayOf(
    -0.574f, 1.430f, 0.144f,
    0.426f, 0.430f, 0.144f,
    0.426f, 1.430f, -0.856f,
)

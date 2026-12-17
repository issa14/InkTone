package com.inktone.feature.reader.rendering

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.inktone.feature.reader.ThemeColors

/** Étiquette de l'annotation portant la couleur que le livre donne à un passage, en `RRGGBB`. */
internal const val BOOK_COLOR_ANNOTATION_TAG = "book-color"

/** Fond et texte du thème, auxquels les couleurs du livre s'ajustent pour rester lisibles. */
data class BookTextColors(val background: Color, val text: Color) {
    fun readable(rgb: Int): Color = ThemeColors.readableOn(background, text, Color(0xFF000000.toInt() or rgb))
}

/** Couleurs du thème de lecture actif ; `null` : les couleurs du livre ne sont pas rendues. */
val LocalBookTextColors = staticCompositionLocalOf<BookTextColors?> { null }

/**
 * Pose les couleurs du livre ajustées à [book], puis celle des liens, qui l'emporte. Posé à
 * l'affichage : la mesure des pages n'en dépend pas.
 */
internal fun AnnotatedString.withTextColors(link: Color, book: BookTextColors?): AnnotatedString {
    val colored = if (book == null) emptyList() else getStringAnnotations(BOOK_COLOR_ANNOTATION_TAG, 0, length)
    val links = if (link == Color.Unspecified) emptyList() else getStringAnnotations(LINK_ANNOTATION_TAG, 0, length)
    if (colored.isEmpty() && links.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withTextColors)
        val readable = HashMap<String, Color>()
        colored.forEach { range ->
            val color = readable.getOrPut(range.item) { book!!.readable(range.item.toInt(16)) }
            addStyle(SpanStyle(color = color), range.start, range.end)
        }
        links.forEach { addStyle(SpanStyle(color = link), it.start, it.end) }
    }
}

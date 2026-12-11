package com.inktone.feature.reader.rendering

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import com.inktone.core.designsystem.AppSymbol
import com.inktone.domain.model.Annotation
import com.inktone.feature.reader.justifiedBoundingBox

/*
 * Repère des notes dans le texte (audit UX 16) : un passage annoté d'une note ressemblait
 * trait pour trait à un simple surlignage. Une petite icône Note se pose en exposant après
 * son dernier caractère. Elle est dessinée par-dessus le texte, comme les images en ligne :
 * le texte mesuré par la pagination ne change pas. Un appui sur le passage ouvre déjà la note.
 */

private const val NOTE_MARK_TAG = "inktone-note-mark"

/** Marque la fin d'[annotation] si elle porte une note et finit avant [localEndExclusive] compris. */
internal fun AnnotatedString.Builder.addNoteMark(annotation: Annotation, globalEndExclusive: Int, localEndExclusive: Int) {
    if (annotation.content.isNullOrBlank() || localEndExclusive <= 0) return
    if (annotation.endLocator.charOffset > globalEndExclusive) return
    addStringAnnotation(NOTE_MARK_TAG, annotation.id, localEndExclusive - 1, localEndExclusive)
}

/** Offset local du dernier caractère de chaque passage noté de [text]. */
internal fun noteMarkOffsets(text: AnnotatedString): List<Int> =
    text.getStringAnnotations(NOTE_MARK_TAG, 0, text.length).map { it.start }

@Composable
internal fun rememberNoteMarkPainter(): Painter = painterResource(AppSymbol.Note.default)

/** Icône de [sizePx] en exposant, juste après chaque caractère de [offsets]. */
internal fun DrawScope.drawNoteMarks(offsets: List<Int>, layout: TextLayoutResult, painter: Painter, tint: Color, sizePx: Float) {
    if (offsets.isEmpty() || tint == Color.Unspecified) return
    val filter = ColorFilter.tint(tint)
    val length = layout.layoutInput.text.length
    for (offset in offsets) {
        if (offset !in 0 until length) continue
        val box = layout.justifiedBoundingBox(offset)
        // Ancrée sur la ligne de base : le haut de la boîte inclut l'interligne et
        // posait l'icône sur la ligne du dessus.
        val baseline = layout.getLineBaseline(layout.getLineForOffset(offset))
        translate(box.right + sizePx * NOTE_MARK_GAP, baseline - sizePx * NOTE_MARK_RAISE) {
            with(painter) { draw(Size(sizePx, sizePx), colorFilter = filter) }
        }
    }
}

/** Hauteur du bas de l'icône sous son sommet, en tailles d'icône : un exposant, comme un appel de note. */
private const val NOTE_MARK_RAISE = 1.5f
private const val NOTE_MARK_GAP = 0.08f

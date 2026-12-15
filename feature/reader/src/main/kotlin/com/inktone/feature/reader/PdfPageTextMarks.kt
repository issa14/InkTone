package com.inktone.feature.reader

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationKind
import com.inktone.domain.model.PageArea
import com.inktone.feature.reader.selection.SelectionHandle
import kotlin.math.hypot

/** Ce que le Lecteur fait d'un geste sur le texte d'une page PDF. */
internal class PdfTextActions(
    val textOffsetAt: suspend (pageIndex: Int, x: Float, y: Float) -> Int?,
    val textAreas: suspend (pageIndex: Int, start: Int, endExclusive: Int) -> List<PageArea>,
    /** Appui long : sélectionner le mot à cet offset de la page. */
    val onSelectWord: (pageIndex: Int, offset: Int) -> Unit,
    /** Poignée déplacée : nouvelle plage, bornes incluses, sur la page courante. */
    val onSelectionChanged: (anchor: Int, focus: Int) -> Unit,
    /** Bornes fenêtre de la sélection pour son menu ; `null` pendant un glissement. */
    val onSelectionBounds: (Rect?) -> Unit,
    val onAnnotationTapped: (Annotation, Rect) -> Unit,
    /** Appui sur la page pendant une sélection : il la referme, comme en EPUB. */
    val onSelectionCleared: () -> Unit = {},
) {
    companion object {
        val None = PdfTextActions({ _, _, _ -> null }, { _, _, _ -> emptyList() }, { _, _ -> }, { _, _ -> }, {}, { _, _ -> })
    }
}

/**
 * Narration de la page [page] : phrase et mot lus, en offsets de la page, lus au
 * dessin ; un mot égal à la phrase (voix sans repères par mot) n'est pas dessiné
 * à part (ADR-021).
 */
internal class PdfNarration(
    val page: Int,
    val sentence: androidx.compose.runtime.State<IntRange?>,
    val word: androidx.compose.runtime.State<IntRange?>,
    val colors: NarrationColors,
)

/** Sélection en cours et annotations, à dessiner sur les pages. */
internal class PdfTextMarksInput(
    val selectionPage: Int,
    val selection: IntRange?,
    val annotations: List<Annotation>,
    val selectionColor: Color,
    val handleColor: Color,
)

/**
 * Rectangles de la sélection et des annotations, par page, en fractions de la page
 * entière ; placés au dessin dans le rectangle affiché, zoom et rognage compris.
 */
@Stable
internal class PdfPageTextMarks(private val pdfTextAreas: suspend (pageIndex: Int, start: Int, endExclusive: Int) -> List<PageArea>) {

    /** Rectangles d'une plage, un par ligne : PDFium en donne un par mot, la teinte aurait des trous. */
    private suspend fun textAreas(pageIndex: Int, start: Int, endExclusive: Int): List<PageArea> =
        mergeLines(pdfTextAreas(pageIndex, start, endExclusive))

    val selection = mutableStateMapOf<Int, List<PageArea>>()
    val annotations = mutableStateMapOf<Int, List<Pair<Annotation, List<PageArea>>>>()
    val narratedSentence = mutableStateMapOf<Int, List<PageArea>>()
    val narratedWord = mutableStateMapOf<Int, List<PageArea>>()

    suspend fun refreshNarration(pageIndex: Int, sentence: IntRange?, word: IntRange?) {
        if (sentence == null) narratedSentence.remove(pageIndex)
        else narratedSentence[pageIndex] = textAreas(pageIndex, sentence.first, sentence.last + 1)
        if (word == null || word == sentence) narratedWord.remove(pageIndex)
        else narratedWord[pageIndex] = textAreas(pageIndex, word.first, word.last + 1)
    }

    suspend fun refreshSelection(pageIndex: Int, range: IntRange?) {
        if (range == null) {
            selection.remove(pageIndex)
            return
        }
        selection[pageIndex] = textAreas(pageIndex, range.first, range.last + 1)
    }

    suspend fun refreshAnnotations(pageIndex: Int, all: List<Annotation>) {
        val onPage = all.filter { it.startLocator.chapterIndex == pageIndex }
        annotations[pageIndex] = onPage.map { annotation ->
            annotation to textAreas(pageIndex, annotation.startLocator.charOffset, annotation.endLocator.charOffset)
        }
    }

    fun draw(
        scope: DrawScope,
        pageIndex: Int,
        frame: PageFrame,
        pageRect: Rect,
        input: PdfTextMarksInput,
        handleRadius: Float,
        narrationColors: NarrationColors? = null,
        paper: Color = Color.White,
    ) =
        with(scope) {
            if (narrationColors != null) {
                // Le texte est dans l'image, sous ces couleurs pensées pour passer sous le texte :
                // fondues dans la page, elles teintent le papier et laissent l'encre intacte.
                val blend = if (paper.luminance() < DARK_PAPER) BlendMode.Screen else BlendMode.Multiply
                val corner = androidx.compose.ui.geometry.CornerRadius(handleRadius / 3, handleRadius / 3)
                narratedSentence[pageIndex].orEmpty().forEach { area ->
                    val rect = frame.place(area, pageRect)
                    drawRoundRect(narrationColors.sentence, rect.topLeft, rect.size, corner, blendMode = blend)
                }
                narratedWord[pageIndex].orEmpty().forEach { area ->
                    val rect = frame.place(area, pageRect)
                    drawRoundRect(narrationColors.wordPill, rect.topLeft, rect.size, corner, blendMode = blend)
                }
            }
            annotations[pageIndex].orEmpty().forEach { (annotation, areas) ->
                val color = annotation.color.toComposeColor()
                areas.forEach { area ->
                    val rect = frame.place(area, pageRect)
                    when (annotation.kind) {
                        AnnotationKind.HIGHLIGHT -> drawRect(color.copy(alpha = HIGHLIGHT_ALPHA), rect.topLeft, rect.size)
                        AnnotationKind.UNDERLINE -> drawLine(color, rect.bottomLeft, rect.bottomRight, strokeWidth = rect.height * LINE_RATIO)
                        AnnotationKind.STRIKETHROUGH -> drawLine(color, rect.centerLeft, rect.centerRight, strokeWidth = rect.height * LINE_RATIO)
                    }
                }
            }
            val selected = selection[pageIndex].orEmpty().map { frame.place(it, pageRect) }
            selected.forEach { drawRect(input.selectionColor, it.topLeft, it.size) }
            handlePoints(selected, handleRadius)?.let { (start, end) ->
                drawCircle(input.handleColor, handleRadius, start)
                drawCircle(input.handleColor, handleRadius, end)
            }
        }

    /** Poignée sous [point], ou `null` ; la cible tactile dépasse le cercle dessiné. */
    fun handleAt(pageIndex: Int, frame: PageFrame, pageRect: Rect, point: Offset, handleRadius: Float, touchRadius: Float): SelectionHandle? {
        val selected = selection[pageIndex].orEmpty().map { frame.place(it, pageRect) }
        val (start, end) = handlePoints(selected, handleRadius) ?: return null
        val toStart = hypot(point.x - start.x, point.y - start.y)
        val toEnd = hypot(point.x - end.x, point.y - end.y)
        return when {
            toEnd <= touchRadius && toEnd <= toStart -> SelectionHandle.END
            toStart <= touchRadius -> SelectionHandle.START
            else -> null
        }
    }

    /** Annotation sous [point] et son étendue affichée. */
    /** Entre annotations qui se chevauchent, la plus courte, comme dans un EPUB (`annotationAtOffset`). */
    fun annotationAt(pageIndex: Int, frame: PageFrame, pageRect: Rect, point: Offset): Pair<Annotation, Rect>? =
        annotations[pageIndex].orEmpty()
            .map { (annotation, areas) -> annotation to areas.map { frame.place(it, pageRect) } }
            .filter { (_, rects) -> rects.any { it.contains(point) } }
            .minByOrNull { (annotation, _) -> annotation.endLocator.charOffset - annotation.startLocator.charOffset }
            ?.let { (annotation, rects) -> annotation to rects.union() }

    /** Étendue affichée de la sélection de la page, ou `null`. */
    fun selectionRect(pageIndex: Int, frame: PageFrame, pageRect: Rect): Rect? =
        selection[pageIndex]?.takeIf { it.isNotEmpty() }?.map { frame.place(it, pageRect) }?.union()

    private fun handlePoints(selected: List<Rect>, radius: Float): Pair<Offset, Offset>? {
        if (selected.isEmpty()) return null
        val first = selected.first()
        val last = selected.last()
        // Le cercle pend sous la ligne, côté extérieur de la sélection, comme en EPUB.
        return Offset(first.left - radius, first.bottom + radius) to Offset(last.right + radius, last.bottom + radius)
    }

    private fun List<Rect>.union() = Rect(minOf { it.left }, minOf { it.top }, maxOf { it.right }, maxOf { it.bottom })

    private companion object {
        const val HIGHLIGHT_ALPHA = 0.4f
        const val DARK_PAPER = 0.5f
        const val LINE_RATIO = 0.08f
    }
}

/**
 * Réunit les rectangles d'une même ligne, ceux qui se recouvrent sur plus de la
 * moitié de la hauteur du plus petit, en un seul, de leur bord gauche au droit.
 * L'ordre des lignes est gardé.
 */
internal fun mergeLines(areas: List<PageArea>): List<PageArea> {
    val lines = mutableListOf<PageArea>()
    for (area in areas) {
        val index = lines.indexOfFirst { line ->
            val overlap = minOf(line.bottom, area.bottom) - maxOf(line.top, area.top)
            overlap > minOf(line.bottom - line.top, area.bottom - area.top) / 2
        }
        if (index < 0) {
            lines += area
        } else {
            val line = lines[index]
            lines[index] = PageArea(
                minOf(line.left, area.left), minOf(line.top, area.top),
                maxOf(line.right, area.right), maxOf(line.bottom, area.bottom),
            )
        }
    }
    return lines
}

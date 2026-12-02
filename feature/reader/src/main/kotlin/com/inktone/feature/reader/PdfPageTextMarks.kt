package com.inktone.feature.reader

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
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
internal class PdfPageTextMarks(private val textAreas: suspend (pageIndex: Int, start: Int, endExclusive: Int) -> List<PageArea>) {
    val selection = mutableStateMapOf<Int, List<PageArea>>()
    val annotations = mutableStateMapOf<Int, List<Pair<Annotation, List<PageArea>>>>()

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

    fun draw(scope: DrawScope, pageIndex: Int, frame: PageFrame, pageRect: Rect, input: PdfTextMarksInput, handleRadius: Float) =
        with(scope) {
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
    fun annotationAt(pageIndex: Int, frame: PageFrame, pageRect: Rect, point: Offset): Pair<Annotation, Rect>? {
        for ((annotation, areas) in annotations[pageIndex].orEmpty()) {
            val rects = areas.map { frame.place(it, pageRect) }
            if (rects.any { it.contains(point) }) return annotation to rects.union()
        }
        return null
    }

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
        const val LINE_RATIO = 0.08f
    }
}

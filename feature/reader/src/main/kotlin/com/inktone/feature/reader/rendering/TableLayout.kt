package com.inktone.feature.reader.rendering

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import com.inktone.domain.model.BlockAlignment
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.TableCell
import kotlin.math.ceil

/** Écart entre deux colonnes d'un tableau, en em du texte courant. */
internal const val TABLE_COLUMN_GAP_EM = 1f

/** Marge au-dessus et au-dessous du texte d'une rangée, en em : place des filets qui les séparent. */
internal const val TABLE_ROW_PADDING_EM = 0.3f

/** Écart minimal entre un tableau et le texte voisin, en em : ses filets ne touchent pas les lignes. */
internal const val TABLE_OUTER_GAP_EM = 0.6f

/** Part de la page que prend au plus une colonne d'un tableau qui la dépasse : la suivante se devine. */
private const val OVERFLOWING_COLUMN_SHARE = 0.45f

/** Largeur de l'estompe au bord d'un tableau coupé, en em. */
private const val CUT_FADE_EM = 2.5f

/** Coupe le tableau au bord de la page en l'estompant : il continue, un appui l'ouvre en grand. */
internal fun Modifier.cutTableEdge(isCut: Boolean, rtl: Boolean, emPx: Float): Modifier = if (!isCut) this else {
    clipToBounds()
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val fade = emPx * CUT_FADE_EM
            val from = if (rtl) fade else size.width - fade
            val to = if (rtl) 0f else size.width
            drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = from, endX = to), blendMode = BlendMode.DstIn)
        }
}

/** Colonnes d'un tableau, en px depuis son bord de début. */
@Immutable
data class TableColumns(
    val starts: List<Float>,
    val widths: List<Float>,
    /** Place où le tableau s'affiche ; plus étroite que lui, elle n'en montre que les premières colonnes. */
    val visibleWidth: Float = starts.last() + widths.last(),
) {
    fun cellStart(cell: TableCell): Float = starts[cell.column]

    /** Vrai si [cell] commence dans la page ; au-delà, elle n'est ni dessinée ni comptée dans la hauteur. */
    fun isVisible(cell: TableCell): Boolean = cellStart(cell) < visibleWidth

    /** Largeur de [cell], colonnes fusionnées et écarts entre elles compris. */
    fun cellWidth(cell: TableCell): Float {
        val last = cell.column + cell.columnSpan - 1
        return starts[last] + widths[last] - starts[cell.column]
    }

    val totalWidth: Float get() = starts.last() + widths.last()

    /** Le tableau dépasse la page : il s'y coupe au bord, et s'ouvre en grand ([LocalTableViewer]). */
    val isCut: Boolean get() = totalWidth > visibleWidth

    /** Bord gauche de [cell] : les colonnes d'un tableau écrit de droite à gauche partent de la droite. */
    fun cellX(cell: TableCell, rtl: Boolean): Float =
        if (rtl) visibleWidth - cellStart(cell) - cellWidth(cell) else cellStart(cell)

    /** Étendues horizontales des colonnes [ranges] (`TableRow.continuedColumns`), où le filet s'interrompt. */
    fun spansOf(ranges: List<IntRange>, rtl: Boolean): List<ClosedFloatingPointRange<Float>> = ranges.map { range ->
        val cell = TableCell(0, 0, range.first, range.last - range.first + 1)
        val x = cellX(cell, rtl)
        x..(x + cellWidth(cell))
    }
}

/**
 * Largeurs de colonnes à la manière d'un navigateur, d'après la largeur la plus étroite que
 * prend chacune (son mot le plus long) et la plus large (ses lignes sans retour) : la plus large
 * si tout tient, sinon la place restante partagée selon ce que chaque colonne gagnerait à
 * s'élargir. Des mots trop longs pour tenir ensemble ne se coupent pas : les colonnes débordent, à
 * leur largeur naturelle bornée à [overflowLimit].
 */
internal fun distributeColumnWidths(minWidths: List<Float>, maxWidths: List<Float>, available: Float, overflowLimit: Float): List<Float> {
    val sumMin = minWidths.sum()
    val sumMax = maxWidths.sum()
    return when {
        sumMax <= available -> maxWidths
        sumMin <= available -> {
            val slack = available - sumMin
            val flex = sumMax - sumMin
            minWidths.indices.map { minWidths[it] + if (flex > 0f) slack * (maxWidths[it] - minWidths[it]) / flex else 0f }
        }
        else -> naturalColumnWidths(minWidths, maxWidths, overflowLimit)
    }
}

/** Largeur naturelle de chaque colonne, bornée à [limit] sauf si son mot le plus long la dépasse. */
internal fun naturalColumnWidths(minWidths: List<Float>, maxWidths: List<Float>, limit: Float): List<Float> =
    minWidths.zip(maxWidths) { min, max -> maxOf(min, minOf(max, limit)) }

/**
 * Colonnes du tableau formé de [rows], toutes du même [com.inktone.domain.model.TableRow.tableId],
 * dans [availableWidth] px. Une cellule fusionnée élargit au besoin, à parts égales, les colonnes
 * qu'elle couvre. Avec [maxColumnWidth], chaque colonne prend plutôt sa largeur naturelle, bornée
 * ainsi, quelle que soit la place.
 */
internal fun measureTableColumns(
    rows: List<BookBlock.ParagraphBlock>,
    cellText: (BookBlock.ParagraphBlock, TableCell) -> AnnotatedString,
    styleOf: (BookBlock.ParagraphBlock, TableCell) -> TextStyle,
    measurer: TextMeasurer,
    availableWidth: Float,
    gapPx: Float,
    maxColumnWidth: Float? = null,
): TableColumns {
    val columnCount = rows.first().tableRow!!.columnCount
    val minWidths = FloatArray(columnCount)
    val maxWidths = FloatArray(columnCount)
    val spanning = mutableListOf<Triple<TableCell, Float, Float>>()
    for (row in rows) {
        for (cell in row.tableRow!!.cells) {
            if (cell.start == cell.end) continue
            val intrinsics = measurer.measure(cellText(row, cell), styleOf(row, cell)).multiParagraph.intrinsics
            val min = ceil(intrinsics.minIntrinsicWidth)
            val max = ceil(intrinsics.maxIntrinsicWidth)
            if (cell.columnSpan == 1) {
                minWidths[cell.column] = maxOf(minWidths[cell.column], min)
                maxWidths[cell.column] = maxOf(maxWidths[cell.column], max)
            } else {
                spanning += Triple(cell, min, max)
            }
        }
    }
    for ((cell, min, max) in spanning) {
        val covered = cell.column until cell.column + cell.columnSpan
        val gaps = gapPx * (cell.columnSpan - 1)
        val missingMin = min - gaps - covered.sumOf { minWidths[it].toDouble() }.toFloat()
        if (missingMin > 0f) covered.forEach { minWidths[it] += missingMin / cell.columnSpan }
        val missingMax = max - gaps - covered.sumOf { maxWidths[it].toDouble() }.toFloat()
        if (missingMax > 0f) covered.forEach { maxWidths[it] += missingMax / cell.columnSpan }
    }
    for (i in 0 until columnCount) maxWidths[i] = maxOf(maxWidths[i], minWidths[i])

    val available = (availableWidth - gapPx * (columnCount - 1)).coerceAtLeast(columnCount.toFloat())
    val widths = if (maxColumnWidth != null) {
        naturalColumnWidths(minWidths.toList(), maxWidths.toList(), maxColumnWidth)
    } else {
        distributeColumnWidths(minWidths.toList(), maxWidths.toList(), available, overflowLimit = availableWidth * OVERFLOWING_COLUMN_SHARE)
    }
    val starts = widths.runningFold(0f) { start, width -> start + width + gapPx }.dropLast(1)
    val total = starts.last() + widths.last()
    // Tolérance d'arrondi : un tableau qui remplit juste la page n'est pas coupé.
    return TableColumns(starts, widths, visibleWidth = if (total > availableWidth + 1f) availableWidth else total)
}

/**
 * Style d'une cellule : celui de sa rangée, aligné comme la cellule. Pas de justification : elle
 * ouvre des trous dans une colonne étroite.
 */
internal fun TextStyle.forTableCell(cell: TableCell): TextStyle = copy(
    textAlign = when (cell.alignment) {
        BlockAlignment.CENTER -> TextAlign.Center
        BlockAlignment.END -> TextAlign.End
        BlockAlignment.START -> TextAlign.Start
    },
    hyphens = Hyphens.None,
    textIndent = null,
)

/** Hauteur d'une rangée : sa cellule visible la plus haute, marges comprises. */
internal fun measureTableRowHeight(
    row: BookBlock.ParagraphBlock,
    columns: TableColumns,
    cellText: (TableCell) -> AnnotatedString,
    style: TextStyle,
    measurer: TextMeasurer,
    paddingPx: Float,
): Float {
    val tallest = row.tableRow!!.cells.filter { it.start < it.end && columns.isVisible(it) }.maxOfOrNull { cell ->
        val width = columns.cellWidth(cell).toInt().coerceAtLeast(1)
        measurer.measure(cellText(cell), style.forTableCell(cell), constraints = Constraints(maxWidth = width)).size.height.toFloat()
    } ?: 0f
    return tallest + paddingPx * 2
}

/** Largeur d'un em du texte courant en px ; 16 sp si le style n'en déclare pas. */
internal fun emPx(style: TextStyle, density: Density): Float = with(density) {
    if (style.fontSize.isSp) style.fontSize.toPx() else DEFAULT_EM_SP * this.density * fontScale
}

private const val DEFAULT_EM_SP = 16f

/**
 * Colonnes des tableaux d'un chapitre en défilement, calculées à la première rangée affichée
 * de chacun et gardées pour les suivantes : elles doivent toutes s'aligner sur les mêmes.
 */
class TableLayouts(
    private val blocks: List<BookBlock>,
    private val measurer: TextMeasurer,
    private val density: Density,
    private val fonts: BookFonts = BookFonts.NONE,
) {
    private val rowsByTable: Map<Int, List<BookBlock.ParagraphBlock>> by lazy {
        blocks.filterIsInstance<BookBlock.ParagraphBlock>().filter { it.tableRow != null }.groupBy { it.tableRow!!.tableId }
    }
    private val cache = mutableMapOf<Triple<Int, Int, TextStyle>, TableColumns>()

    fun isFirstRow(row: BookBlock.ParagraphBlock): Boolean = rowsByTable[row.tableRow?.tableId]?.firstOrNull() === row

    fun columns(row: BookBlock.ParagraphBlock, availableWidthPx: Int, baseStyle: TextStyle): TableColumns {
        val tableId = row.tableRow!!.tableId
        return cache.getOrPut(Triple(tableId, availableWidthPx, baseStyle)) {
            measureTableColumns(
                rows = rowsByTable[tableId] ?: listOf(row),
                cellText = { block, cell -> scrollCellText(block, cell, fonts) },
                styleOf = { block, cell -> BookBlockStyleMapper.textStyleFor(block, baseStyle).forTableCell(cell) },
                measurer = measurer,
                availableWidth = availableWidthPx.toFloat(),
                gapPx = emPx(baseStyle, density) * TABLE_COLUMN_GAP_EM,
            )
        }
    }
}

/** Texte d'une cellule en défilement, tiré de celui de sa rangée. */
internal fun scrollCellText(row: BookBlock.ParagraphBlock, cell: TableCell, fonts: BookFonts = BookFonts.NONE): AnnotatedString =
    BookBlockStyleMapper.buildAnnotatedString(row.richText, fonts).subSequence(cell.start, cell.end)

/** Colonnes des tableaux du chapitre affiché en défilement ; absent ailleurs (PDF). */
val LocalTableLayouts = staticCompositionLocalOf<TableLayouts?> { null }

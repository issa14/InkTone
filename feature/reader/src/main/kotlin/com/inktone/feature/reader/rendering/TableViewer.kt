package com.inktone.feature.reader.rendering

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.model.BlockDirection
import com.inktone.domain.model.BookBlock
import com.inktone.feature.reader.R
import kotlin.math.roundToInt

/** Ouvre en grand le tableau `tableId` du chapitre affiché ; fourni par l'écran du Lecteur, absent ailleurs. */
val LocalTableViewer = staticCompositionLocalOf<((tableId: Int) -> Unit)?> { null }

/** Largeur au-delà de laquelle le texte d'une colonne passe à la ligne, en em : une longue phrase reste lisible. */
private const val MAX_COLUMN_WIDTH_EM = 16f

/**
 * Tableau trop large pour la page, en plein écran : ses colonnes à leur largeur naturelle, qu'on
 * parcourt dans les deux sens. Son texte se sélectionne et se copie, ses liens se touchent.
 *
 * @param rows rangées du tableau, dans l'ordre.
 */
@Composable
internal fun TableViewer(
    rows: List<BookBlock.ParagraphBlock>,
    baseTextStyle: TextStyle,
    fonts: BookFonts,
    background: Color,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val em = emPx(baseTextStyle, density)
    val columns = remember(rows, baseTextStyle, fonts, density) {
        measureTableColumns(
            rows = rows,
            cellText = { row, cell -> scrollCellText(row, cell, fonts) },
            styleOf = { row, cell -> BookBlockStyleMapper.textStyleFor(row, baseTextStyle).forTableCell(cell) },
            measurer = measurer,
            availableWidth = Float.POSITIVE_INFINITY,
            gapPx = em * TABLE_COLUMN_GAP_EM,
            maxColumnWidth = em * MAX_COLUMN_WIDTH_EM,
        )
    }
    val linkColor = LocalLinkColor.current
    val bookColors = LocalBookTextColors.current
    val onLinkTapped by rememberUpdatedState(LocalLinkTapHandler.current)
    val ruleColor = baseTextStyle.color.takeOrElse { Color.Gray }.copy(alpha = TABLE_RULE_ALPHA)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ImmersiveDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .windowInsetsPadding(WindowInsets.displayCutout),
        ) {
            IconButton(
                onClick = onDismiss,
                colors = IconButtonDefaults.iconButtonColors(contentColor = baseTextStyle.color),
                modifier = Modifier.padding(InkToneSpacing.sm),
            ) {
                AppIcon(AppSymbol.Close, contentDescription = stringResource(R.string.table_viewer_close))
            }
            SelectionContainer {
                Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                    val tableWidth = with(density) { columns.totalWidth.toDp() }
                    LazyColumn(
                        contentPadding = PaddingValues(start = InkToneSpacing.lg, end = InkToneSpacing.lg, bottom = InkToneSpacing.xl),
                        modifier = Modifier.fillMaxHeight().width(tableWidth + InkToneSpacing.lg * 2),
                    ) {
                        itemsIndexed(rows) { index, row ->
                            val rtl = row.direction == BlockDirection.RTL
                            val gaps = remember(columns, row) { columns.spansOf(row.tableRow!!.continuedColumns, rtl) }
                            Box(
                                Modifier
                                    .width(tableWidth)
                                    .drawBehind { drawTableRules(ruleColor, isFirstRow = index == 0, gaps) }
                                    .padding(vertical = with(density) { (em * TABLE_ROW_PADDING_EM).toDp() }),
                            ) {
                                row.tableRow!!.cells.filter { it.start < it.end }.forEach { cell ->
                                    Text(
                                        text = remember(row, cell, fonts, linkColor, bookColors) {
                                            scrollCellText(row, cell, fonts).withTextColors(linkColor, bookColors).withClickableLinks { onLinkTapped(it) }
                                        },
                                        style = BookBlockStyleMapper.textStyleFor(row, baseTextStyle).forTableCell(cell),
                                        modifier = Modifier
                                            .offset { IntOffset(columns.cellX(cell, rtl).roundToInt(), 0) }
                                            .width(with(density) { columns.cellWidth(cell).toDp() }),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

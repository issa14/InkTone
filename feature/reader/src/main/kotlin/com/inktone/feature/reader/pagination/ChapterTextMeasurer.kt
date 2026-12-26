package com.inktone.feature.reader.pagination

import androidx.compose.ui.unit.sp
import com.inktone.domain.model.BlockDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import com.inktone.domain.model.BlockAlignment
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.Sentence
import com.inktone.feature.reader.rendering.BookBlockStyleMapper
import com.inktone.feature.reader.rendering.BookFonts
import com.inktone.feature.reader.rendering.addListMarker
import com.inktone.feature.reader.rendering.measureTableRowHeight
import com.inktone.feature.reader.rendering.measureTableColumns
import com.inktone.feature.reader.rendering.forTableCell
import com.inktone.feature.reader.rendering.emPx
import com.inktone.feature.reader.rendering.TABLE_OUTER_GAP_EM
import com.inktone.feature.reader.rendering.TABLE_ROW_PADDING_EM
import com.inktone.feature.reader.rendering.TABLE_COLUMN_GAP_EM
import com.inktone.domain.model.TableCell
import androidx.compose.ui.unit.Density
import kotlin.math.roundToInt

/**
 * Résultat de la mesure d'un chapitre — entier ou d'un préfixe borné
 * (voir `measureFirstPage`). `annotatedString` est réutilisé tel quel
 * par le rendu du mode pagé (3a.2) — tranché par offset selon la page,
 * jamais reconstruit par page ni par mot prononcé (voir l'exigence de
 * coût de recomposition de 3a.2). `sentenceStartOffsets[i]` est
 * l'offset, dans ce même `annotatedString`, où commence la phrase
 * d'index global `i` (même indexation que `chapter.sentences`) — sa
 * taille indique combien de phrases, depuis le début du chapitre, sont
 * couvertes par cette mesure : moins que le total pour un préfixe, tout
 * le chapitre sinon.
 */
data class ChapterMeasurement(
    val annotatedString: AnnotatedString,
    val lines: List<LineGeometry>,
    val sentenceStartOffsets: List<Int>,
    /** Images du chapitre couvertes par cette mesure, désignées par [ImageAnchor.imageIndex]. */
    val images: List<BookBlock.ImageBlock> = emptyList(),
    val imageAnchors: List<ImageAnchor> = emptyList(),
    /** Rangées de tableau, chacune mesurée comme une seule ligne de [lines], dans l'ordre du texte. */
    val tableRows: List<MeasuredTableRow> = emptyList(),
    /** Paragraphes en retrait de fin, mesurés à leur largeur, dans l'ordre du texte. */
    val narrowedBlocks: List<NarrowedBlock> = emptyList(),
    /** Espace en tête du chapitre, au-dessus de son premier bloc : il n'a pas de séparateur où se poser. */
    val leadingSpacePx: Float = 0f,
)

/**
 * Paragraphe plus étroit que la colonne, de [endIndentPx] du côté de fin : un retrait que
 * `TextIndent` ne sait pas poser. Ses lignes de [ChapterMeasurement.lines] sont celles de cette
 * largeur, et ses pages le dessinent à part, à la même largeur.
 */
data class NarrowedBlock(val offsetRange: IntRange, val endIndentPx: Int, val endOnLeft: Boolean)

/**
 * Rangée de tableau en mode Pages : une ligne du moteur de pagination, haute de sa cellule la plus
 * haute, dessinée en grille. Son texte reste dans [ChapterMeasurement.annotatedString].
 *
 * @param offsetRange texte de la rangée dans le repère de la mesure.
 */
data class MeasuredTableRow(
    val offsetRange: IntRange,
    val cells: List<PlacedTableCell>,
    val heightPx: Float,
    val paddingPx: Float,
    val widthPx: Float,
    val isFirstRow: Boolean,
    /** Étendues où le filet du bas s'interrompt : cellules qui continuent dans la rangée suivante. */
    val ruleGapsPx: List<ClosedFloatingPointRange<Float>> = emptyList(),
    /** Tableau coupé au bord de la page, qu'un appui ouvre en grand ; `null` s'il tient. */
    val cutTableId: Int? = null,
    val isRtl: Boolean = false,
)

/** Cellule non vide d'une [MeasuredTableRow], à [xPx] du bord de début du tableau. */
data class PlacedTableCell(val offsetRange: IntRange, val xPx: Float, val widthPx: Float, val cell: TableCell)

/**
 * Indexe les phrases par [Sentence.blockIndex], en un seul passage (O(n)).
 * Partagé entre le mesureur ([ChapterTextMeasurer.measureRich]) et le
 * compteur d'offsets mesurables ([measurableOffsetCount]) : filtrer
 * `sentences.filter { it.blockIndex == X }` une fois par bloc rendait la
 * mesure quadratique sur les longs chapitres (O(blocs × phrases)).
 */
internal fun sentencesByBlockIndex(sentences: List<Sentence>): Map<Int, List<Sentence>> =
    sentences.groupBy { it.blockIndex }

/**
 * Adaptateur Compose du moteur de pagination (Tâche 3a.1, étapes 1-4) :
 * construit l'AnnotatedString du chapitre (ou d'un préfixe, 3a.3) en
 * préservant les `ParagraphStyle` réels de l'EPUB (voir `spanStyleFor` —
 * 3a.2 restaure leur rendu, les conserver ici évite de les reperdre au
 * passage), mesure via `TextMeasurer` avec le `TextStyle` réellement
 * appliqué au rendu, puis extrait la géométrie ligne par ligne du
 * `TextLayoutResult` pour le moteur pur (`VirtualPaginationEngine`).
 *
 * Écart déclaré (3a.1, toujours vrai en 3a.3) : cet adaptateur dépend de
 * `TextMeasurer` (Compose UI / mesure de police Android réelle), donc
 * non exécutable en test JVM pur. Couvert par `ChapterTextMeasurerTest`
 * (Robolectric) — voir son KDoc pour un écart d'environnement distinct
 * (métriques de police dégénérées dans le sandbox de développement).
 */
class ChapterTextMeasurer(
    private val textMeasurer: TextMeasurer,
    private val density: Density,
    /** Polices du livre appliquées aux passages qui les demandent ; aucune hors du réglage. */
    private val bookFonts: BookFonts = BookFonts.NONE,
    /** Espacement supplémentaire entre paragraphes, en em (réglage utilisateur). */
    private val paragraphSpacingEm: Float = 0f,
) {

    /** Mesure le chapitre entier. Coût proportionnel à sa longueur. */
    fun measure(chapter: Chapter, baseStyle: TextStyle, maxWidthPx: Int): ChapterMeasurement {
        return measureRich(chapter, baseStyle, maxWidthPx, maxChars = Int.MAX_VALUE)
    }

    fun measureFirstPage(
        chapter: Chapter,
        baseStyle: TextStyle,
        maxWidthPx: Int,
        prefixCharBudget: Int = DEFAULT_PREFIX_CHAR_BUDGET,
    ): ChapterMeasurement {
        return measureRich(chapter, baseStyle, maxWidthPx, maxChars = prefixCharBudget)
    }

    private fun measureBuilt(
        annotatedString: AnnotatedString,
        sentenceStartOffsets: List<Int>,
        baseStyle: TextStyle,
        maxWidthPx: Int,
    ): ChapterMeasurement {
        if (annotatedString.text.isEmpty()) {
            return ChapterMeasurement(annotatedString, emptyList(), sentenceStartOffsets)
        }

        val layoutResult = textMeasurer.measure(
            text = annotatedString,
            style = baseStyle,
            constraints = Constraints(maxWidth = maxWidthPx),
        )

        val lines = (0 until layoutResult.lineCount).map { lineIndex ->
            val start = layoutResult.getLineStart(lineIndex)
            val visibleEnd = layoutResult.getLineEnd(lineIndex, visibleEnd = true)
            LineGeometry(
                top = layoutResult.getLineTop(lineIndex),
                bottom = layoutResult.getLineBottom(lineIndex),
                startOffset = start,
                // Le séparateur sans chasse est écarté comme un « \n » : sinon la page, bornée
                // inclusivement par cette fin, gardait le 1er caractère du paragraphe suivant.
                endOffset = if (visibleEnd > start && annotatedString[visibleEnd - 1] == PARAGRAPH_SEPARATOR_INVISIBLE) visibleEnd - 1 else visibleEnd,
            )
        }

        return ChapterMeasurement(annotatedString, lines, sentenceStartOffsets)
    }

    // ---- Rich measurement (batching, Palier 3.5) ----

    /**
     * Mesure un chapitre [ChapterContent.Rich] par lots de ~10 000
     * caractères pour éviter les crashs de texture Compose sur les longs
     * chapitres (dépassement de la taille maximale de texture GPU).
     *
     * ## Algorithme
     *
     * 1. Borner les [BookBlock.ParagraphBlock]/[BookBlock.HeadingBlock] au
     *    budget total [maxChars] (préfixe, [measureFirstPage] — jamais
     *    borné pour [measure], budget = `Int.MAX_VALUE`).
     * 2. Découper le résultat en lots de [MAX_BATCH_CHARS] caractères max
     *    — TOUJOURS appliqué, indépendamment de [maxChars] : c'est la
     *    seule protection contre le dépassement de texture GPU sur un
     *    chapitre long, y compris pour [measure] (préfixe illimité).
     *    Frontières de lot TOUJOURS entre deux blocs (jamais au milieu).
     * 3. Mesurer chaque lot indépendamment via [measureBuilt].
     * 4. Accumuler les [LineGeometry] avec `top`/`bottom` ajustés
     *    (décalage vertical cumulatif).
     * 5. Accumuler les `sentenceStartOffsets` dans l'espace global
     *    (somme des longueurs de tous les lots précédents).
     */
    private fun measureRich(
        chapter: Chapter,
        baseStyle: TextStyle,
        maxWidthPx: Int,
        maxChars: Int,
    ): ChapterMeasurement {
        val content = chapter.content as? ChapterContent.Rich
            ?: error("ChapterTextMeasurer.measureRich appelé sur un chapitre sans ChapterContent.Rich (${chapter.href})")
        // Index des phrases par bloc, construit UNE FOIS (O(n)) puis partagé
        // entre tous les lots : le filtrage par bloc répété dans
        // `buildBatchAnnotatedString` était quadratique (voir §4.5 de
        // l'audit de réactivité).
        val sentencesByBlock = sentencesByBlockIndex(chapter.sentences)
        // IndexedValue : conserve l'index ORIGINAL dans `content.blocks` — le
        // même référentiel que Sentence.blockIndex — pour retrouver les
        // phrases de chaque bloc plus bas malgré le filtrage.
        val textBlocks = content.blocks.withIndex().filter {
            it.value is BookBlock.ParagraphBlock || it.value is BookBlock.HeadingBlock
        }
        if (textBlocks.isEmpty()) {
            val images = content.blocks.filterIsInstance<BookBlock.ImageBlock>()
            return ChapterMeasurement(
                AnnotatedString(""), emptyList(), emptyList(),
                images = images,
                imageAnchors = images.indices.map { imageIndex ->
                    val image = images[imageIndex]
                    ImageAnchor(
                        textOffset = 0,
                        imageIndex = imageIndex,
                        aspectRatio = image.aspectRatioOrSquare(),
                    )
                },
            )
        }

        // 1. Borner au budget total demandé — [maxChars] est un budget de
        //    PRÉFIXE (measureFirstPage), pas une taille de lot. Avant ce
        //    correctif, [buildBatches] recevait directement [maxChars] comme
        //    seuil de lot : measure() (maxChars = Int.MAX_VALUE) produisait
        //    alors un unique lot contenant TOUT le chapitre (aucun
        //    découpage réel), et measureFirstPage() mesurait la totalité du
        //    chapitre au lieu de s'arrêter au préfixe — les deux à l'inverse
        //    de l'intention du Palier 3.5.
        val boundedBlocks = mutableListOf<IndexedValue<BookBlock>>()
        var runningChars = 0
        for (indexed in textBlocks) {
            boundedBlocks.add(indexed)
            runningChars += textLengthOf(indexed.value)
            if (runningChars >= maxChars) break
        }

        // 2. Découper le préfixe borné en lots de taille structurelle fixe
        //    (MAX_BATCH_CHARS) — toujours appliqué, indépendamment de
        //    [maxChars], seule protection réelle contre le dépassement de
        //    texture GPU sur un chapitre long.
        val batches = buildBatches(boundedBlocks, MAX_BATCH_CHARS)
        if (batches.isEmpty()) {
            return ChapterMeasurement(AnnotatedString(""), emptyList(), emptyList())
        }

        // 3. Mesurer chaque lot et accumuler
        val allLines = mutableListOf<LineGeometry>()
        val allSentenceOffsets = mutableListOf<Int>()
        val textBlockStarts = mutableMapOf<Int, Int>()
        val batchAnnotatedStrings = mutableListOf<AnnotatedString>()
        var cumulativeTop = 0f
        var globalOffset = 0

        batches.forEachIndexed { batchIndex, batch ->
            val (annotatedString, localOffsets) = buildBatchAnnotatedString(
                blocks = batch,
                sentencesByBlock = sentencesByBlock,
                onBlockStart = { originalIndex, start -> textBlockStarts[originalIndex] = start + globalOffset },
                baseStyle = baseStyle,
                columnWidthEm = maxWidthPx / emPx(baseStyle, density),
                // Un séparateur d'un caractère doit suivre TOUT bloc de texte
                // suivi d'un autre, y compris à une frontière de lot — sinon
                // l'espace d'offsets global dérive de 1 caractère par
                // frontière face à celui de JsoupChapterParser (même
                // convention de séparateur, voir Chapter.sentences), et
                // les offsets TTS/sélection calculés par ReaderScreen en
                // mode SCROLL (qui utilise ce même Chapter.sentences)
                // désynchronisent du rendu pagé pour tout chapitre
                // dépassant MAX_BATCH_CHARS.
                nextBlockAfterBatch = batches.getOrNull(batchIndex + 1)?.first(),
                allBlocks = content.blocks,
            )
            batchAnnotatedStrings.add(annotatedString)
            val measurement = measureBuilt(annotatedString, localOffsets, baseStyle, maxWidthPx)

            // Ajuster les lignes dans l'espace global : `top`/`bottom` sont
            // décalés de la hauteur cumulée des lots précédents, ET
            // `startOffset`/`endOffset` du nombre de caractères déjà
            // consommés (`globalOffset`) — SANS ce second décalage, les
            // offsets de lignes du lot 2+ retombaient à 0 (espace LOCAL du
            // lot) alors que `annotatedString` et les offsets de phrases
            // sont, eux, en espace GLOBAL : `computePageLineRanges` pouvait
            // alors produire des `pageOffsetRange` vides (start > end) sur
            // toute page chevauchant une frontière de lot — la page blanche
            // observée sur appareil. Les deux décalages vont de pair.
            for (line in measurement.lines) {
                allLines.add(
                    line.copy(
                        top = line.top + cumulativeTop,
                        bottom = line.bottom + cumulativeTop,
                        startOffset = line.startOffset + globalOffset,
                        endOffset = line.endOffset + globalOffset,
                    ),
                )
            }

            // Ajuster les offsets de phrase dans l'espace global
            for (offset in measurement.sentenceStartOffsets) {
                allSentenceOffsets.add(offset + globalOffset)
            }

            cumulativeTop += measurement.lines.lastOrNull()?.bottom ?: 0f
            globalOffset += annotatedString.text.length
        }

        // Bug réel trouvé sur appareil (page blanche après ~3 swipes en
        // mode paginé) : l'ancien code ne stockait que le PREMIER lot
        // (`firstBatchAnnotated`) en croyant qu'il « suffisait comme
        // référence pour les offsets ». Faux : `buildPageAnnotatedString`
        // (PagedChapterContent) tranche le TEXTE de la page à partir de cet
        // `AnnotatedString` — au-delà des MAX_BATCH_CHARS premiers
        // caractères, la tranche tombait hors du texte stocké et rendait
        // une page vide. Le rendu doit disposer du texte INTÉGRAL : on
        // concatène donc tous les lots. Chaque lot porte déjà son
        // séparateur de fin (`nextBlockAfterBatch`), et `globalOffset`
        // en tient compte — la concaténation directe préserve exactement
        // l'espace d'offsets global de `allLines`/`allSentenceOffsets`.
        // La mesure, elle, reste bien par lots (protection texture GPU) :
        // concaténer des AnnotatedString ne déclenche aucune mesure.
        val fullAnnotatedString = when (batchAnnotatedStrings.size) {
            0 -> AnnotatedString("")
            1 -> batchAnnotatedStrings[0]
            else -> buildAnnotatedString {
                batchAnnotatedStrings.forEach { append(it) }
            }
        }
        val em = emPx(baseStyle, density)
        val columnWidthEm = maxWidthPx / em
        val (images, anchors) = imageAnchorsOf(
            blocks = content.blocks,
            textBlockStarts = textBlockStarts,
            coversAllText = boundedBlocks.size == textBlocks.size,
            textLength = fullAnnotatedString.length,
            spacePx = { block -> (block?.spaceBefore?.inEm(columnWidthEm) ?: 0f) * em },
        )
        val leadingSpacePx = (content.blocks.firstOrNull()?.spaceBefore?.inEm(columnWidthEm) ?: 0f) * em
        val (narrowLines, narrowedBlocks) = layoutNarrowedBlocks(content.blocks, textBlockStarts, fullAnnotatedString, allLines, baseStyle, maxWidthPx)
        val (lines, tableRows) = layoutTableRows(content.blocks, textBlockStarts, fullAnnotatedString, narrowLines, baseStyle, maxWidthPx)
        return ChapterMeasurement(fullAnnotatedString, lines, allSentenceOffsets, images, anchors, tableRows, narrowedBlocks, leadingSpacePx)
    }

    /**
     * Remplace les lignes de chaque rangée de tableau par une ligne unique, haute de sa cellule la
     * plus haute à sa largeur de colonne, et décale d'autant les lignes qui suivent. Les colonnes
     * viennent de toutes les rangées du tableau, mesurées ou non : un préfixe les a déjà justes.
     */
    private fun layoutTableRows(
        blocks: List<BookBlock>,
        textBlockStarts: Map<Int, Int>,
        text: AnnotatedString,
        lines: List<LineGeometry>,
        baseStyle: TextStyle,
        maxWidthPx: Int,
    ): Pair<List<LineGeometry>, List<MeasuredTableRow>> {
        val rows = blocks.withIndex().mapNotNull { (index, block) ->
            val start = textBlockStarts[index] ?: return@mapNotNull null
            (block as? BookBlock.ParagraphBlock)?.takeIf { it.tableRow != null }?.let { start to it }
        }
        if (rows.isEmpty()) return lines to emptyList()

        val em = emPx(baseStyle, density)
        val padding = em * TABLE_ROW_PADDING_EM
        val allRows = blocks.filterIsInstance<BookBlock.ParagraphBlock>().filter { it.tableRow != null }
        val firstRows = allRows.distinctBy { it.tableRow!!.tableId }.toSet()
        val columnsByTable = allRows.groupBy { it.tableRow!!.tableId }.mapValues { (_, tableRows) ->
            measureTableColumns(
                rows = tableRows,
                cellText = { row, cell -> BookBlockStyleMapper.buildAnnotatedString(row.richText, bookFonts).subSequence(cell.start, cell.end) },
                styleOf = { row, cell -> BookBlockStyleMapper.textStyleFor(row, baseStyle).forTableCell(cell) },
                measurer = textMeasurer,
                availableWidth = maxWidthPx.toFloat(),
                gapPx = em * TABLE_COLUMN_GAP_EM,
            )
        }

        val result = ArrayList<LineGeometry>(lines.size)
        val measuredRows = mutableListOf<MeasuredTableRow>()
        var shift = 0f
        var cursor = 0
        for ((rowStart, row) in rows) {
            val rowEnd = rowStart + row.richText.plainText.length
            while (cursor < lines.size && lines[cursor].startOffset < rowStart) {
                result += lines[cursor].shiftedBy(shift)
                cursor++
            }
            val first = cursor
            while (cursor < lines.size && lines[cursor].startOffset < rowEnd) cursor++
            if (cursor == first) continue
            val columns = columnsByTable.getValue(row.tableRow!!.tableId)
            val height = measureTableRowHeight(
                row = row,
                columns = columns,
                cellText = { cell -> text.subSequence(rowStart + cell.start, rowStart + cell.end) },
                style = baseStyle,
                measurer = textMeasurer,
                paddingPx = padding,
            )
            val top = lines[first].top + shift
            result += LineGeometry(top = top, bottom = top + height, startOffset = rowStart, endOffset = lines[cursor - 1].endOffset)
            shift += height - (lines[cursor - 1].bottom - lines[first].top)
            measuredRows += MeasuredTableRow(
                offsetRange = rowStart until rowEnd,
                cells = row.tableRow!!.cells.filter { it.start < it.end && columns.isVisible(it) }.map { cell ->
                    PlacedTableCell(
                        (rowStart + cell.start) until (rowStart + cell.end),
                        columns.cellX(cell, rtl = row.direction == BlockDirection.RTL),
                        columns.cellWidth(cell),
                        cell,
                    )
                },
                heightPx = height,
                paddingPx = padding,
                widthPx = columns.visibleWidth,
                isFirstRow = row in firstRows,
                ruleGapsPx = columns.spansOf(row.tableRow!!.continuedColumns, rtl = row.direction == BlockDirection.RTL),
                isRtl = row.direction == BlockDirection.RTL,
                cutTableId = row.tableRow!!.tableId.takeIf { columns.isCut },
            )
        }
        while (cursor < lines.size) result += lines[cursor++].shiftedBy(shift)
        return result to measuredRows
    }

    /**
     * Remplace les lignes de chaque paragraphe en retrait de fin par celles du paragraphe mesuré
     * seul à sa largeur, et décale d'autant les lignes qui suivent. Son style de paragraphe propre
     * ([hasOwnParagraphStyle]) le borne : mesuré seul, il garde retraits et interligne.
     */
    private fun layoutNarrowedBlocks(
        blocks: List<BookBlock>,
        textBlockStarts: Map<Int, Int>,
        text: AnnotatedString,
        lines: List<LineGeometry>,
        baseStyle: TextStyle,
        maxWidthPx: Int,
    ): Pair<List<LineGeometry>, List<NarrowedBlock>> {
        val em = emPx(baseStyle, density)
        val narrowed = blocks.withIndex().mapNotNull { (index, block) ->
            val start = textBlockStarts[index] ?: return@mapNotNull null
            val text = when (block) {
                is BookBlock.ParagraphBlock -> block.richText
                is BookBlock.HeadingBlock -> block.richText
                else -> return@mapNotNull null
            }
            val blockEm = em * block.fontScale
            val endPx = (BookBlockStyleMapper.endIndentFor(block, maxWidthPx / blockEm) * blockEm).roundToInt()
            if (endPx <= 0) return@mapNotNull null
            NarrowedBlock(start until start + text.plainText.length, endPx, BookBlockStyleMapper.endIndentOnLeft(block))
        }
        if (narrowed.isEmpty()) return lines to emptyList()

        val result = ArrayList<LineGeometry>(lines.size)
        var shift = 0f
        var cursor = 0
        for (block in narrowed) {
            while (cursor < lines.size && lines[cursor].startOffset < block.offsetRange.first) {
                result += lines[cursor++].shiftedBy(shift)
            }
            val first = cursor
            while (cursor < lines.size && lines[cursor].startOffset <= block.offsetRange.last) cursor++
            if (cursor == first) continue
            val alone = measureBuilt(
                text.subSequence(block.offsetRange.first, block.offsetRange.last + 1),
                emptyList(),
                baseStyle,
                maxWidthPx - block.endIndentPx,
            ).lines
            val top = lines[first].top + shift
            alone.forEach { line ->
                result += line.copy(
                    top = top + line.top,
                    bottom = top + line.bottom,
                    startOffset = line.startOffset + block.offsetRange.first,
                    endOffset = line.endOffset + block.offsetRange.first,
                )
            }
            shift += (alone.lastOrNull()?.bottom ?: 0f) - (lines[cursor - 1].bottom - lines[first].top)
        }
        while (cursor < lines.size) result += lines[cursor++].shiftedBy(shift)
        return result to narrowed
    }

    private fun LineGeometry.shiftedBy(dy: Float): LineGeometry = if (dy == 0f) this else copy(top = top + dy, bottom = bottom + dy)


    /**
     * Ancre chaque image au début du premier bloc de texte mesuré qui la suit.
     * Une image sans texte mesuré après elle n'est retenue que si la mesure
     * couvre tout le texte (image de fin de chapitre) : dans un préfixe, sa
     * place n'est pas encore connue.
     */
    private fun imageAnchorsOf(
        blocks: List<BookBlock>,
        textBlockStarts: Map<Int, Int>,
        coversAllText: Boolean,
        textLength: Int,
        spacePx: (BookBlock?) -> Float,
    ): Pair<List<BookBlock.ImageBlock>, List<ImageAnchor>> {
        val images = mutableListOf<BookBlock.ImageBlock>()
        val anchors = mutableListOf<ImageAnchor>()
        blocks.forEachIndexed { index, block ->
            if (block !is BookBlock.ImageBlock) return@forEachIndexed
            val nextCaptionIndex = (index + 1).takeIf { next ->
                (blocks.getOrNull(next) as? BookBlock.ParagraphBlock)?.isFigureCaption == true
            }
            val previousCaptionIndex = (index - 1).takeIf { previous ->
                (blocks.getOrNull(previous) as? BookBlock.ParagraphBlock)?.isFigureCaption == true &&
                    blocks.getOrNull(previous - 1) !is BookBlock.ImageBlock
            }
            val captionIndex = nextCaptionIndex ?: previousCaptionIndex
            val captionStart = captionIndex?.let { textBlockStarts[it] }
            val captionBlock = captionIndex?.let { blocks[it] as? BookBlock.ParagraphBlock }
            val captionRange = if (captionStart != null && captionBlock != null) {
                captionStart..(captionStart + captionBlock.richText.plainText.lastIndex)
            } else {
                null
            }
            val nextTextStart = captionStart
                ?: ((index + 1) until blocks.size).firstNotNullOfOrNull { textBlockStarts[it] }
            val offset = nextTextStart ?: if (coversAllText) textLength else return@forEachIndexed
            anchors.add(
                ImageAnchor(
                    textOffset = offset,
                    imageIndex = images.size,
                    aspectRatio = block.aspectRatioOrSquare(),
                    captionOffsetRange = captionRange,
                    captionBeforeImage = previousCaptionIndex != null && nextCaptionIndex == null,
                    // En tête du chapitre, l'espace de l'image est celui du chapitre ([ChapterMeasurement.leadingSpacePx]).
                    spaceBeforePx = if (index == 0) 0f else spacePx(block),
                    spaceAfterPx = if (nextCaptionIndex != null) 0f else spacePx(blocks.getOrNull(index + 1)?.takeIf { it !is BookBlock.ImageBlock }),
                ),
            )
            images.add(block)
        }
        return images to anchors
    }

    private fun BookBlock.ImageBlock.aspectRatioOrSquare(): Float {
        val width = intrinsicWidth
        val height = intrinsicHeight
        return if (width != null && height != null && width > 0 && height > 0) {
            width.toFloat() / height
        } else {
            1f
        }
    }

    /**
     * Découpe les blocs de texte en lots de [maxChars] caractères max.
     * Les frontières tombent toujours entre deux blocs.
     */
    private fun buildBatches(
        textBlocks: List<IndexedValue<BookBlock>>,
        maxChars: Int,
    ): List<List<IndexedValue<BookBlock>>> {
        val batches = mutableListOf<List<IndexedValue<BookBlock>>>()
        var currentBatch = mutableListOf<IndexedValue<BookBlock>>()
        var currentChars = 0

        for (indexed in textBlocks) {
            val blockLen = textLengthOf(indexed.value)
            // Si ajouter ce bloc dépasserait la limite et le batch
            // courant n'est pas vide, on le ferme.
            if (currentChars > 0 && currentChars + blockLen > maxChars) {
                batches.add(currentBatch.toList())
                currentBatch = mutableListOf()
                currentChars = 0
            }
            currentBatch.add(indexed)
            currentChars += blockLen
        }
        if (currentBatch.isNotEmpty()) {
            batches.add(currentBatch.toList())
        }
        return batches
    }

    private fun textLengthOf(block: BookBlock): Int = when (block) {
        is BookBlock.ParagraphBlock -> block.richText.plainText.length
        is BookBlock.HeadingBlock -> block.richText.plainText.length
        else -> 0
    }

    /**
     * Construit un [AnnotatedString] et les offsets de DÉBUT DE PHRASE
     * (pas de bloc) locaux pour un lot de blocs, à partir de [sentences]
     * (`chapter.sentences`, filtrées par [Sentence.blockIndex] pour
     * retrouver celles de chaque bloc). Un séparateur d'un caractère suit
     * chaque bloc qui en précède un autre ([separatorBetween]), dans ce lot
     * ou en tête du suivant ([nextBlockAfterBatch]).
     *
     * Repli sur UN offset = le début du bloc lui-même quand aucune
     * [Sentence] n'a de [Sentence.blockIndex] pointant vers ce bloc —
     * jamais un bloc sans aucune entrée. Couvre le cas réel où plusieurs
     * phrases partagent un bloc (le cas voulu, précis), et le cas où
     * [sentences] ne porte pas de `blockIndex` valide (fixtures qui ne le
     * renseignent pas) sans jamais désynchroniser `sentenceStartOffsets`
     * du nombre de blocs mesurés.
     *
     * @return Pair(AnnotatedString, List<Int> des offsets de début de phrase)
     */
    private fun buildBatchAnnotatedString(
        blocks: List<IndexedValue<BookBlock>>,
        sentencesByBlock: Map<Int, List<Sentence>>,
        nextBlockAfterBatch: IndexedValue<BookBlock>?,
        allBlocks: List<BookBlock>,
        onBlockStart: (originalIndex: Int, startInBatch: Int) -> Unit,
        baseStyle: TextStyle,
        columnWidthEm: Float,
    ): Pair<AnnotatedString, List<Int>> {
        val sentenceStartOffsets = mutableListOf<Int>()
        val annotatedString = buildAnnotatedString {
            blocks.forEachIndexed { position, (originalIndex, block) ->
                val richText = when (block) {
                    is BookBlock.ParagraphBlock -> block.richText
                    is BookBlock.HeadingBlock -> block.richText
                    else -> null
                } ?: return@forEachIndexed

                val next = blocks.getOrNull(position + 1) ?: nextBlockAfterBatch
                val nextBlock = next?.value
                // Espace propre au-dessus du bloc suivant : le séparateur devient un paragraphe vide
                // de cette hauteur, hors du style de ce bloc ; il garde son seul caractère. Après une
                // image, l'espace va sous l'image ([ImageAnchor.spaceAfterPx]) : le séparateur, lui,
                // se dessine avant elle.
                val imageBetween = next != null && (originalIndex + 1 until next.index).any { allBlocks[it] is BookBlock.ImageBlock }
                val isSameTable = block is BookBlock.ParagraphBlock && block.tableRow != null &&
                    nextBlock is BookBlock.ParagraphBlock && nextBlock.tableRow != null
                val bookSpaceAfter = nextBlock?.spaceBefore?.takeUnless { imageBetween }?.inEm(columnWidthEm)?.takeIf { it > 0f }
                val userSpaceAfter = if (next != null && !imageBetween && !isSameTable && paragraphSpacingEm > 0f) paragraphSpacingEm else 0f
                val entersOrLeavesTable = ((block as? BookBlock.ParagraphBlock)?.tableRow != null) != ((nextBlock as? BookBlock.ParagraphBlock)?.tableRow != null)
                val tableSpaceAfter = if (next != null && !imageBetween && entersOrLeavesTable) TABLE_OUTER_GAP_EM else 0f
                val spaceAfter = maxOf(bookSpaceAfter ?: 0f, userSpaceAfter, tableSpaceAfter).takeIf { it > 0f }
                val appendSeparator = { if (nextBlock != null && spaceAfter == null) append(separatorBetween(block, nextBlock)) }
                val blockStartInBatch = length
                onBlockStart(originalIndex, blockStartInBatch)
                val blockGlobalStart = block.globalOffsetRange?.first ?: 0
                val blockSentences = sentencesByBlock[originalIndex].orEmpty()
                if (blockSentences.isNotEmpty()) {
                    blockSentences.forEach { sentence ->
                        sentenceStartOffsets.add(blockStartInBatch + (sentence.startOffset - blockGlobalStart))
                    }
                } else {
                    sentenceStartOffsets.add(blockStartInBatch)
                }

                val appendRichText = { with(BookBlockStyleMapper) { appendStyledText(richText, bookFonts) } }
                if (block is BookBlock.HeadingBlock) {
                    // Titre mis en forme comme en défilement (D48), par des
                    // styles qui ne changent aucun offset ; l'interligne suit
                    // la taille pour que les lignes d'un titre long ne se
                    // chevauchent pas.
                    val scale = BookBlockStyleMapper.headingScale(block.level)
                    val lineHeight = if (baseStyle.lineHeight.isSp) baseStyle.lineHeight * scale else TextUnit.Unspecified
                    val direction = BookBlockStyleMapper.textDirectionFor(block) ?: TextDirection.Unspecified
                    val indent = BookBlockStyleMapper.textIndentFor(block, columnWidthEm = columnWidthEm)
                    withStyle(ParagraphStyle(lineHeight = lineHeight, textAlign = block.alignment.toTextAlign(), textDirection = direction, textIndent = indent)) {
                        withStyle(SpanStyle(fontSize = scale.em, fontWeight = FontWeight.Bold)) { appendRichText() }
                        appendSeparator()
                    }
                } else if (hasOwnParagraphStyle(block)) {
                    // Taille posée par le livre : comme un titre, l'interligne la suit (D48). Le retrait,
                    // en em du paragraphe, se convertit en em du style de base qui le porte.
                    val scale = block.fontScale
                    val indent = BookBlockStyleMapper.textIndentFor(block, emScale = scale, columnWidthEm = columnWidthEm)
                    val lineHeight = if (scale != 1f && baseStyle.lineHeight.isSp) baseStyle.lineHeight * scale else TextUnit.Unspecified
                    val direction = BookBlockStyleMapper.textDirectionFor(block) ?: TextDirection.Unspecified
                    withStyle(ParagraphStyle(textAlign = block.alignment.toTextAlign(), textDirection = direction, textIndent = indent, lineHeight = lineHeight)) {
                        addListMarker(block, length)
                        if (scale == 1f) {
                            appendRichText()
                        } else {
                            withStyle(SpanStyle(fontSize = scale.em)) { appendRichText() }
                        }
                        appendSeparator()
                    }
                } else {
                    appendRichText()
                    appendSeparator()
                }
                if (spaceAfter != null) {
                    val height = if (baseStyle.fontSize.isSp) (baseStyle.fontSize.value * spaceAfter).sp else spaceAfter.em
                    // Sans Trim.None, Compose rogne le haut et le bas de cette ligne unique : il n'en
                    // resterait que la hauteur de la police, quel que soit l'espace.
                    withStyle(ParagraphStyle(lineHeight = height, lineHeightStyle = SPACE_LINE_HEIGHT_STYLE)) { append(PARAGRAPH_SEPARATOR_INVISIBLE) }
                }
            }
        }
        return annotatedString to sentenceStartOffsets
    }

    private fun hasOwnParagraphStyle(block: BookBlock): Boolean =
        block is BookBlock.HeadingBlock || block.alignment != BlockAlignment.START ||
            block.firstLineIndentEm != 0f || block.startIndentEm > 0f || block.fontScale != 1f ||
            block.firstLineIndentFraction != 0f || block.startIndentFraction > 0f ||
            block.direction != BlockDirection.AUTO ||
            (block is BookBlock.ParagraphBlock && (block.endIndentEm > 0f || block.endIndentFraction > 0f))

    /**
     * Séparateur placé à la fin de [block], dans son style. Une frontière de `ParagraphStyle`
     * coupe déjà le paragraphe : un « \n » de plus y formait un paragraphe vide, soit deux
     * lignes blanches entre deux paragraphes en retrait. Elle reçoit donc un caractère sans
     * chasse, qui garde l'offset du parseur sans rien dessiner.
     */
    private fun separatorBetween(block: BookBlock, next: BookBlock): Char =
        if (hasOwnParagraphStyle(block) || hasOwnParagraphStyle(next)) PARAGRAPH_SEPARATOR_INVISIBLE else '\n'

    private fun BlockAlignment.toTextAlign(): TextAlign = when (this) {
        BlockAlignment.CENTER -> TextAlign.Center
        BlockAlignment.END -> TextAlign.End
        BlockAlignment.START -> TextAlign.Unspecified
    }

    internal companion object {
        /** Séparateur entre deux blocs déjà coupés par leur style de paragraphe (U+200B). */
        const val PARAGRAPH_SEPARATOR_INVISIBLE = '\u200B'
        private val SPACE_LINE_HEIGHT_STYLE = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        private const val DEFAULT_PREFIX_CHAR_BUDGET = 6000
        /** Taille max d'un lot en caractères (Plan v3, Palier 3.5). */
        private const val MAX_BATCH_CHARS = 10_000
    }
}

package com.inktone.feature.reader.rendering

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.BlockDirection
import com.inktone.domain.model.BookBlock
import com.inktone.domain.service.EpubResourceResolver
import com.inktone.feature.reader.justifiedCharAt
import com.inktone.feature.reader.NarrationColors
import com.inktone.feature.reader.R
import com.inktone.feature.reader.absoluteRangePath
import com.inktone.feature.reader.annotationSpanStyle
import com.inktone.feature.reader.rangeBoundsInWindow
import com.inktone.feature.reader.rememberNarrationDrawState
import com.inktone.feature.reader.selection.LocalVisibleTextRegistry
import com.inktone.feature.reader.selection.VisibleTextRegistry
import com.inktone.feature.reader.toComposeColor

/**
 * Rendu d'un [BookBlock] — unité atomique du flux de lecture.
 *
 * ## Pont TTS ↔ UI — Algorithme O(log n)
 *
 * Quand le TTS signale un mot à l'offset global `charOffset` :
 * 1. Trouver le bloc contenant cet offset via recherche dichotomique
 *    sur `blocks.map { it.globalOffsetRange!!.start }`.
 * 2. `val localOffset = charOffset - block.globalOffsetRange!!.start`.
 * 3. Appliquer le surlignage dans le `Text` de CE bloc uniquement.
 *
 * Cette recherche est faite UNE FOIS par `ReaderScreen` (offset absolu →
 * `IntRange` absolu, cf. `absoluteHighlightedRange` du mode SCROLL) ; ce
 * composable ne fait ensuite qu'une soustraction locale par bloc,
 * exactement comme `PageBlock` (mode PAGED) le fait par page.
 *
 * ## Sélection libre + popup d'action
 *
 * Tous les paragraphes rendent par `Text` ([ParagraphBlockText]) : la
 * sélection est une plage absolue du chapitre, dessinée dans chaque bloc
 * qu'elle touche. Fonctions partagées avec `PageBlock` (`PagedChapterContent.kt`) :
 * [rangeBoundsInWindow], [absoluteRangePath], `LocalTextSelectionColors`.
 *
 * @param block Le bloc à rendre.
 * @param baseTextStyle Style de texte de base (taille, police, couleur du thème).
 * @param resolver Résolveur de ressources EPUB (pour les images).
 * @param publicationId ID de la publication (pour les images).
 * @param chapterIndex Index du chapitre courant (filtrage des [annotations]).
 * @param annotations Annotations du chapitre courant, pour le fond de surlignage persistant.
 * @param highlightedRange Offset absolu (chapitre) du mot actuellement prononcé par le TTS, ou null.
 * @param freeSelectedRange Offset absolu (chapitre) de la sélection libre active, ou null.
 * @param onFreeSelectionChanged Sélection libre modifiée (offsets absolus inclusifs).
 * @param onFreeSelectionCleared Sélection libre annulée explicitement par l'utilisateur.
 * @param onClick Bascule HUD/topbar — tap hors sélection.
 * @param isReadingRulerEnabled Si vrai, remonte [onCurrentLineY] pour ce bloc quand il porte le mot actif.
 */
@Composable
fun BookBlockItem(
    block: BookBlock,
    baseTextStyle: TextStyle,
    resolver: EpubResourceResolver? = null,
    publicationId: String = "",
    chapterIndex: Int = 0,
    annotations: List<Annotation> = emptyList(),
    highlightedRange: State<IntRange?> = rememberUpdatedState(null),
    /** Phrase en cours de narration, offsets absolus du chapitre ; teinte douce sous le mot. */
    narratedSentenceRange: State<IntRange?> = rememberUpdatedState(null),
    narrationColors: NarrationColors = NarrationColors.None,
    reduceMotion: Boolean = false,
    freeSelectedRange: State<IntRange?> = rememberUpdatedState(null),
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit = { _, _ -> },
    onFreeSelectionCleared: () -> Unit = {},
    onClick: () -> Unit = {},
    // Lot 23, tâche 11 — un tap qui tombe DANS une annotation déjà posée
    // déclenche ce callback avec ses bornes fenêtre plutôt que [onClick]
    // (bascule HUD). `bounds` peut être `null` si le layout n'est pas
    // encore disponible — l'appelant doit alors ignorer l'appel plutôt que
    // d'afficher un popup mal positionné.
    onAnnotationTapped: (Annotation, Rect?) -> Unit = { _, _ -> },
    isReadingRulerEnabled: Boolean = false,
    onCurrentLineY: (Dp) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val imageLabel = stringResource(R.string.block_image)
    val tableLayouts = LocalTableLayouts.current
    // Espace propre posé par le livre au-dessus du bloc (saut de scène, titre descendu), comme en mode Pages.
    val density = LocalDensity.current
    val baseEmPx = emPx(baseTextStyle, density)
    val spaceBefore = block.spaceBefore?.inEm(LocalTextColumnWidthPx.current / baseEmPx) ?: 0f
    val modifier = if (spaceBefore > 0f) {
        modifier.padding(top = with(density) { (baseEmPx * spaceBefore).toDp() })
    } else {
        modifier
    }
    when (block) {
        is BookBlock.ParagraphBlock -> if (block.tableRow != null && tableLayouts != null) {
            TableRowBlock(
                block = block,
                tableLayouts = tableLayouts,
                baseTextStyle = baseTextStyle,
                resolver = resolver,
                publicationId = publicationId,
                chapterIndex = chapterIndex,
                annotations = annotations,
                highlightedRange = highlightedRange,
                narratedSentenceRange = narratedSentenceRange,
                narrationColors = narrationColors,
                reduceMotion = reduceMotion,
                freeSelectedRange = freeSelectedRange,
                onFreeSelectionChanged = onFreeSelectionChanged,
                onFreeSelectionCleared = onFreeSelectionCleared,
                onClick = onClick,
                onAnnotationTapped = onAnnotationTapped,
                isReadingRulerEnabled = isReadingRulerEnabled,
                onCurrentLineY = onCurrentLineY,
                modifier = modifier,
            )
        } else {
            val columnWidthPx = LocalTextColumnWidthPx.current
            val blockEmPx = emPx(baseTextStyle, density) * block.fontScale
            val textStyle = BookBlockStyleMapper.textStyleFor(block, baseTextStyle, columnWidthEm = columnWidthPx / blockEmPx)
            val endIndent = with(density) { (BookBlockStyleMapper.endIndentFor(block, columnWidthPx / blockEmPx) * blockEmPx).toDp() }
            val linkColor = LocalLinkColor.current
            val bookColors = LocalBookTextColors.current
            val bookFonts = LocalBookFonts.current
            val blockText = remember(block.richText, annotations, chapterIndex, linkColor, bookColors, bookFonts) {
                buildBlockAnnotatedString(block, chapterIndex, annotations, bookFonts).withTextColors(linkColor, bookColors)
            }
            ParagraphBlockText(
                blockText = blockText,
                publicationId = publicationId.takeIf { resolver != null },
                blockOffsetRange = block.globalOffsetRange,
                plainText = block.richText.plainText,
                textStyle = textStyle,
                annotations = annotations,
                chapterIndex = chapterIndex,
                highlightedRange = highlightedRange,
                narratedSentenceRange = narratedSentenceRange,
                narrationColors = narrationColors,
                reduceMotion = reduceMotion,
                freeSelectedRange = freeSelectedRange,
                onFreeSelectionChanged = onFreeSelectionChanged,
                onFreeSelectionCleared = onFreeSelectionCleared,
                onClick = onClick,
                onAnnotationTapped = onAnnotationTapped,
                isReadingRulerEnabled = isReadingRulerEnabled,
                onCurrentLineY = onCurrentLineY,
                modifier = if (BookBlockStyleMapper.endIndentOnLeft(block)) modifier.absolutePadding(left = endIndent) else modifier.absolutePadding(right = endIndent),
            )
        }

        is BookBlock.HeadingBlock -> {
            val columnWidthPx = LocalTextColumnWidthPx.current
            val headingEmPx = baseEmPx * BookBlockStyleMapper.headingScale(block.level)
            val textStyle = BookBlockStyleMapper.textStyleFor(block, baseTextStyle, columnWidthEm = columnWidthPx / headingEmPx)
            val endIndent = with(density) { (BookBlockStyleMapper.endIndentFor(block, columnWidthPx / baseEmPx) * baseEmPx).toDp() }
            Text(
                text = LocalBookFonts.current.let { fonts ->
                    val bookColors = LocalBookTextColors.current
                    remember(block.richText, fonts, bookColors) {
                        BookBlockStyleMapper.buildAnnotatedString(block.richText, fonts).withTextColors(Color.Unspecified, bookColors)
                    }
                },
                style = textStyle,
                modifier = (if (BookBlockStyleMapper.endIndentOnLeft(block)) modifier.absolutePadding(left = endIndent) else modifier.absolutePadding(right = endIndent))
                    .fillMaxWidth()
                    .padding(top = InkToneSpacing.md, bottom = InkToneSpacing.xs)
                    .semantics { heading() },
            )
        }

        is BookBlock.ImageBlock -> {
            val imgWidth = block.intrinsicWidth
            val imgHeight = block.intrinsicHeight
            // Bug réel trouvé sur appareil : une couverture SVG a des
            // attributs width/height en PIXELS (ex. 479x706), pas en dp —
            // `Modifier.size(imgWidth.dp, imgHeight.dp)` traitait ces
            // pixels comme des dp, produisant soit une boîte énorme
            // débordant l'écran, soit — si un SVG déclare width/height
            // sans viewBox et qu'un parent en amont impose une contrainte
            // nulle — une mesure à 0x0 qui fait disparaître l'image sans
            // erreur visible. Modifier.aspectRatio garde le ratio réel de
            // l'image tout en occupant la largeur disponible du
            // conteneur (réactif, jamais une taille fixe en pixels bruts).
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .then(
                        if (imgWidth != null && imgHeight != null && imgWidth > 0 && imgHeight > 0) {
                            Modifier.aspectRatio(imgWidth.toFloat() / imgHeight.toFloat())
                        } else {
                            Modifier.heightIn(min = 100.dp, max = 300.dp)
                        },
                    )
                    .bookImageGestures(block.href, block.alt, onClick)
                    .semantics {
                        block.alt?.let { contentDescription = it }
                    },
            ) {
                if (resolver != null && publicationId.isNotEmpty()) {
                    AsyncImage(
                        model = EpubImageKey(publicationId, block.href),
                        contentDescription = block.alt,
                        contentScale = ContentScale.Fit,
                        colorFilter = LocalReaderImageFilter.current,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    // Placeholder si pas de resolver (fallback)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .semantics {
                                block.alt?.let { contentDescription = it }
                                    ?: run { contentDescription = imageLabel }
                            },
                    )
                }
            }
        }

        is BookBlock.SeparatorBlock -> {
            HorizontalDivider(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = InkToneSpacing.sm)
                    .semantics { invisibleToUser() },
                color = Color.Gray.copy(alpha = 0.3f),
            )
        }
    }
}

/**
 * Rangée d'un tableau en défilement : chaque cellule est un paragraphe à sa colonne, avec son
 * propre surlignage et sa propre sélection sur sa plage d'offsets ; un filet sépare les rangées.
 */
@Composable
private fun TableRowBlock(
    block: BookBlock.ParagraphBlock,
    tableLayouts: TableLayouts,
    baseTextStyle: TextStyle,
    resolver: EpubResourceResolver?,
    publicationId: String,
    chapterIndex: Int,
    annotations: List<Annotation>,
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    narrationColors: NarrationColors,
    reduceMotion: Boolean,
    freeSelectedRange: State<IntRange?>,
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit,
    onFreeSelectionCleared: () -> Unit,
    onClick: () -> Unit,
    onAnnotationTapped: (Annotation, Rect?) -> Unit,
    isReadingRulerEnabled: Boolean,
    onCurrentLineY: (Dp) -> Unit,
    modifier: Modifier,
) {
    val linkColor = LocalLinkColor.current
    val bookColors = LocalBookTextColors.current
    val bookFonts = LocalBookFonts.current
    val rowText = remember(block.richText, annotations, chapterIndex, linkColor, bookColors, bookFonts) {
        buildBlockAnnotatedString(block, chapterIndex, annotations, bookFonts).withTextColors(linkColor, bookColors)
    }
    val textStyle = BookBlockStyleMapper.textStyleFor(block, baseTextStyle)
    val ruleColor = textStyle.color.takeOrElse { Color.Gray }.copy(alpha = TABLE_RULE_ALPHA)
    val isFirstRow = tableLayouts.isFirstRow(block)
    val density = LocalDensity.current
    val paddingDp = with(density) { (emPx(baseTextStyle, density) * TABLE_ROW_PADDING_EM).toDp() }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = tableLayouts.columns(block, constraints.maxWidth, baseTextStyle)
        val openTable = LocalTableViewer.current?.takeIf { columns.isCut }?.let { open -> { open(block.tableRow!!.tableId) } }
        val rowStart = block.globalOffsetRange.first
        val rtl = block.direction == BlockDirection.RTL
        val ruleGaps = remember(columns, block.tableRow, rtl) { columns.spansOf(block.tableRow!!.continuedColumns, rtl) }
        Box(
            modifier = Modifier
                .width(with(density) { columns.visibleWidth.toDp() })
                .cutTableEdge(columns.isCut, rtl, emPx(baseTextStyle, density))
                .drawBehind { drawTableRules(ruleColor, isFirstRow, ruleGaps) }
                .padding(vertical = paddingDp),
        ) {
            for (cell in block.tableRow!!.cells) {
                if (cell.start == cell.end || !columns.isVisible(cell)) continue
                val cellText = remember(rowText, cell) { rowText.subSequence(cell.start, cell.end) }
                ParagraphBlockText(
                    blockText = cellText,
                    publicationId = publicationId.takeIf { resolver != null },
                    blockOffsetRange = (rowStart + cell.start) until (rowStart + cell.end),
                    plainText = cellText.text,
                    textStyle = textStyle.forTableCell(cell),
                    annotations = annotations,
                    chapterIndex = chapterIndex,
                    highlightedRange = highlightedRange,
                    narratedSentenceRange = narratedSentenceRange,
                    narrationColors = narrationColors,
                    reduceMotion = reduceMotion,
                    freeSelectedRange = freeSelectedRange,
                    onFreeSelectionChanged = onFreeSelectionChanged,
                    onFreeSelectionCleared = onFreeSelectionCleared,
                    onClick = openTable ?: onClick,
                    clickLabel = if (openTable != null) stringResource(R.string.table_viewer_open) else null,
                    onAnnotationTapped = onAnnotationTapped,
                    isReadingRulerEnabled = isReadingRulerEnabled,
                    onCurrentLineY = onCurrentLineY,
                    modifier = Modifier
                        .offset { IntOffset(columns.cellX(cell, rtl).roundToInt(), 0) }
                        .width(with(density) { columns.cellWidth(cell).toDp() }),
                )
            }
        }
    }
}

/**
 * Fond d'annotation persistant pour un [BookBlock.ParagraphBlock] —
 * pendant, à l'échelle du bloc, de `buildPageAnnotatedString`
 * (`PagedChapterContent.kt`) à l'échelle de la page.
 */
private fun buildBlockAnnotatedString(
    block: BookBlock.ParagraphBlock,
    chapterIndex: Int,
    annotations: List<Annotation>,
    fonts: BookFonts,
): AnnotatedString {
    val base = BookBlockStyleMapper.buildAnnotatedString(block.richText, fonts).let { text ->
        if (block.listMarker == null) text else buildAnnotatedString {
            append(text)
            addListMarker(block, 0)
        }
    }
    val range = block.globalOffsetRange
    val overlapping = annotations.filter { annotation ->
        annotation.startLocator.chapterIndex == chapterIndex &&
            annotation.startLocator.charOffset < range.last + 1 &&
            annotation.endLocator.charOffset > range.first
    }
    if (overlapping.isEmpty()) return base

    return buildAnnotatedString {
        append(base)
        for (annotation in overlapping) {
            val localStart = (maxOf(annotation.startLocator.charOffset, range.first) - range.first)
                .coerceIn(0, base.length)
            val localEndExclusive = (minOf(annotation.endLocator.charOffset, range.last + 1) - range.first)
                .coerceIn(localStart, base.length)
            if (localStart < localEndExclusive) {
                addStyle(annotationSpanStyle(annotation.kind, annotation.color), localStart, localEndExclusive)
                addNoteMark(annotation, range.last + 1, localEndExclusive)
            }
        }
    }
}

/**
 * L'annotation dont la plage contient [globalOffset] dans [chapterIndex], ou `null`. Bornes
 * en demi-ouvert `[startLocator, endLocator[`, même convention que [buildBlockAnnotatedString].
 * Entre annotations qui se chevauchent, la plus courte : la plus longue reste touchable
 * ailleurs, la plus courte n'aurait sinon aucun point d'accès.
 */
internal fun annotationAtOffset(annotations: List<Annotation>, chapterIndex: Int, globalOffset: Int): Annotation? =
    annotations
        .filter { annotation ->
            annotation.startLocator.chapterIndex == chapterIndex &&
                annotation.startLocator.charOffset <= globalOffset &&
                annotation.endLocator.charOffset > globalOffset
        }
        .minByOrNull { it.endLocator.charOffset - it.startLocator.charOffset }

/**
 * Rendu par `Text` d'un [BookBlock.ParagraphBlock] : surlignage mot-à-mot TTS,
 * sélection libre, tap sur lien ou annotation.
 *
 * La sélection est dessinée depuis la plage absolue du chapitre, qu'elle tienne
 * ou non dans ce bloc ; un appui long la démarre au mot. Aucun `BasicTextField`,
 * coûteux au défilement (audit réactivité §4.1) : poignées, loupe et popup sont
 * portés par le Lecteur à partir du [VisibleTextRegistry] (ADR-029).
 */
@Composable
private fun ParagraphBlockText(
    blockText: AnnotatedString,
    publicationId: String?,
    blockOffsetRange: IntRange,
    plainText: String,
    textStyle: TextStyle,
    annotations: List<Annotation>,
    chapterIndex: Int,
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    narrationColors: NarrationColors,
    reduceMotion: Boolean,
    freeSelectedRange: State<IntRange?>,
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit,
    onFreeSelectionCleared: () -> Unit,
    onClick: () -> Unit,
    onAnnotationTapped: (Annotation, Rect?) -> Unit,
    isReadingRulerEnabled: Boolean,
    onCurrentLineY: (Dp) -> Unit,
    modifier: Modifier = Modifier,
    clickLabel: String? = null,
) {
    val onLinkTapped = LocalLinkTapHandler.current
    val toggleControlsLabel = clickLabel ?: stringResource(R.string.block_toggle_controls)
    val selectLabel = stringResource(R.string.block_select)
    var textLayoutResult by remember(blockOffsetRange) { mutableStateOf<TextLayoutResult?>(null) }
    val selectionColor = LocalTextSelectionColors.current.backgroundColor
    val inlineImagePainters = rememberInlineImagePainters(blockText, publicationId)
    val imageFilter = LocalReaderImageFilter.current
    val noteMarkPainter = rememberNoteMarkPainter()
    val noteMarkTint = LocalLinkColor.current
    val listMarkerMeasurer = rememberTextMeasurer()
    var textCoordinates by remember(blockOffsetRange) { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    val narrationDrawState = rememberNarrationDrawState(
        highlightedRange = highlightedRange,
        narratedSentenceRange = narratedSentenceRange,
        layout = textLayoutResult,
        offsetRange = blockOffsetRange,
        reduceMotion = reduceMotion,
    )
    val registry = LocalVisibleTextRegistry.current
    if (registry != null) {
        DisposableEffect(registry, blockOffsetRange) {
            registry.register(blockOffsetRange)
            onDispose { registry.unregister(blockOffsetRange) }
        }
    }

    // Le mot prononcé est COLLECTÉ (`snapshotFlow`), jamais lu en clé d'effet :
    // lu pendant la composition, il recomposait ce bloc à chaque mot (audit
    // réactivité §4.2). Même raison pour la sortie de `onTextLayout`.
    LaunchedEffect(textLayoutResult, isReadingRulerEnabled, blockOffsetRange) {
        if (!isReadingRulerEnabled) return@LaunchedEffect
        val layout = textLayoutResult ?: return@LaunchedEffect
        snapshotFlow { highlightedRange.value }.collect { absRange ->
            if (absRange == null) return@collect
            val local = absRange.first - blockOffsetRange.first
            if (local in 0 until layout.layoutInput.text.length) {
                val line = layout.getLineForOffset(local)
                onCurrentLineY(with(density) { layout.getLineTop(line).toDp() })
            }
        }
    }

    Text(
        text = blockText,
        style = textStyle,
        onTextLayout = { layout ->
            textLayoutResult = layout
            registry?.updateLayout(blockOffsetRange, layout)
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .onGloballyPositioned {
                textCoordinates = it
                registry?.updateCoordinates(blockOffsetRange, it)
            }
            .semantics {
                contentDescription = plainText
                onClick(label = toggleControlsLabel) {
                    onClick()
                    true
                }
                setSelection(label = selectLabel) { start, end, _ ->
                    if (start == end) return@setSelection false
                    onFreeSelectionChanged(
                        blockOffsetRange.first + minOf(start, end),
                        blockOffsetRange.first + maxOf(start, end) - 1,
                    )
                    true
                }
            }
            .pointerInput(blockOffsetRange) {
                detectTapGestures(
                    onTap = { position ->
                        // Un tap n'importe où dans le texte ferme la sélection en
                        // cours (le popup ne se ferme pas sur un tap extérieur).
                        if (freeSelectedRange.value != null) {
                            onFreeSelectionCleared()
                            return@detectTapGestures
                        }
                        val layout = textLayoutResult ?: run {
                            onClick()
                            return@detectTapGestures
                        }
                        val localOffset = layout.justifiedCharAt(position)
                        val link = blockText.linkNear(layout, position, LINK_SLOP_X.toPx(), LINK_SLOP_Y.toPx())
                        if (link != null) {
                            onLinkTapped(link)
                            return@detectTapGestures
                        }
                        val globalOffset = blockOffsetRange.first + localOffset
                        val tappedAnnotation = annotationAtOffset(annotations, chapterIndex, globalOffset)
                        if (tappedAnnotation != null) {
                            val absolute = maxOf(tappedAnnotation.startLocator.charOffset, blockOffsetRange.first)..
                                (minOf(tappedAnnotation.endLocator.charOffset, blockOffsetRange.last + 1) - 1)
                            val bounds = rangeBoundsInWindow(layout, textCoordinates, blockOffsetRange, absolute)
                            onAnnotationTapped(tappedAnnotation, bounds)
                        } else {
                            onClick()
                        }
                    },
                    onLongPress = { position ->
                        val layout = textLayoutResult ?: return@detectTapGestures
                        // Le caractère dessiné sous le doigt : en texte justifié, le système
                        // vise un mot plus loin en fin de ligne (Android 14, voir JustifiedTextGeometry).
                        val boundary = layout.getWordBoundary(layout.justifiedCharAt(position))
                        if (boundary.collapsed) return@detectTapGestures
                        onFreeSelectionChanged(
                            blockOffsetRange.first + boundary.start,
                            blockOffsetRange.first + boundary.end - 1,
                        )
                    },
                )
            }
            .drawWithCache {
                // `Path` recalculé seulement quand la plage ou le layout changent (§4.2).
                val layout = textLayoutResult
                val selectionPath = layout?.let { l ->
                    freeSelectedRange.value?.let { absoluteRangePath(l, blockOffsetRange, it) }
                }
                val imageSlots = if (inlineImagePainters.isEmpty() || layout == null) emptyList() else inlineImageSlots(blockText, layout)
                val noteMarks = noteMarkOffsets(blockText)
                val listMarkers = layout?.let { listMarkerSlots(blockText, it, listMarkerMeasurer, textStyle) }.orEmpty()
                onDrawWithContent {
                    narrationDrawState.draw(
                        scope = this,
                        colors = narrationColors,
                        selectionPath = selectionPath,
                        selectionColor = selectionColor,
                    )
                    drawListMarkers(listMarkers)
                    drawInlineImages(imageSlots, inlineImagePainters, imageFilter)
                    if (layout != null) drawNoteMarks(noteMarks, layout, noteMarkPainter, noteMarkTint, NoteMarkSize.toPx())
                }
            },
    )
}

internal val NoteMarkSize = 12.dp

/** Opacité des filets entre les rangées d'un tableau, sur la couleur du texte. */
internal const val TABLE_RULE_ALPHA = 0.25f

/**
 * Filet sous une rangée de tableau, et au-dessus de la première ; celui du bas s'interrompt sous
 * les cellules qui continuent dans la rangée suivante ([gaps], de gauche à droite).
 */
internal fun DrawScope.drawTableRules(color: Color, isFirstRow: Boolean, gaps: List<ClosedFloatingPointRange<Float>> = emptyList()) {
    val stroke = 1.dp.toPx()
    if (isFirstRow) drawLine(color, Offset(0f, stroke / 2), Offset(size.width, stroke / 2), stroke)
    val y = size.height - stroke / 2
    var x = 0f
    for (gap in gaps.sortedBy { it.start }) {
        if (gap.start > x) drawLine(color, Offset(x, y), Offset(gap.start, y), stroke)
        x = maxOf(x, gap.endInclusive)
    }
    if (x < size.width) drawLine(color, Offset(x, y), Offset(size.width, y), stroke)
}

/** Largeur du texte en défilement, en px, où se résolvent les retraits posés en pourcentage ; 0 = inconnue. */
val LocalTextColumnWidthPx = staticCompositionLocalOf { 0f }

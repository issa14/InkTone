package com.inktone.feature.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.feature.reader.rendering.BookBlockItem
import com.inktone.feature.reader.selection.LocalVisibleTextRegistry
import com.inktone.feature.reader.selection.SelectionHandlesOverlay
import com.inktone.feature.reader.selection.VisibleTextRegistry
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.res.stringResource
import com.inktone.core.ui.positionText
import com.inktone.core.ui.resolve
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/** Élément du flux de texte d'un PDF : repère de page, bloc de texte, ou page pas encore lue. */
internal sealed interface PdfTextEntry {
    val page: Int
    val key: String

    data class Marker(override val page: Int) : PdfTextEntry {
        override val key get() = "p$page"
    }

    data class Block(override val page: Int, val index: Int, val block: BookBlock) : PdfTextEntry {
        override val key get() = "p$page-b$index"
    }

    data class Pending(override val page: Int) : PdfTextEntry {
        override val key get() = "p$page-pending"
    }

    data class Textless(override val page: Int) : PdfTextEntry {
        override val key get() = "p$page-textless"
    }
}

/**
 * Flux de toutes les pages, dans l'ordre. Une page pas encore lue occupe un
 * emplacement d'attente ; une page lue sans texte (image) est signalée.
 */
internal fun pdfTextEntries(chapters: List<Chapter>, textlessPages: Set<Int>): List<PdfTextEntry> =
    chapters.indices.flatMap { page ->
        val blocks = (chapters[page].content as? ChapterContent.Rich)?.blocks.orEmpty()
        val body = when {
            blocks.isNotEmpty() -> blocks.mapIndexed { index, block -> PdfTextEntry.Block(page, index, block) }
            page in textlessPages -> listOf(PdfTextEntry.Textless(page))
            else -> listOf(PdfTextEntry.Pending(page))
        }
        // Repère avant chaque page sauf la première : le texte reste découpé comme le livre.
        if (page == 0) body else listOf(PdfTextEntry.Marker(page)) + body
    }

/**
 * Mode Texte d'un PDF : le texte extrait de ses pages, en défilement continu, mis
 * en forme par les réglages de lecture comme un EPUB. Les positions restent celles
 * des pages (ADR-017 volet 3) : la page lue est celle qui ouvre l'écran.
 */
@Composable
internal fun PdfTextFlow(
    chapters: List<Chapter>,
    textlessPages: Set<Int>,
    currentPageIndex: Int,
    initialPageOffset: Float,
    isPlaying: Boolean,
    narratedBlockIndex: State<Int?>,
    textStyle: TextStyle,
    margin: Dp,
    markerColor: Color,
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    wordHighlightColor: Color,
    narrationColors: NarrationColors,
    reduceMotion: Boolean,
    onPageIndexChanged: (Int) -> Unit,
    onPageOffsetChanged: (Float) -> Unit,
    onPagesVisible: (IntRange) -> Unit,
    onTap: () -> Unit,
    pageTurnRequests: Flow<Int>,
    annotations: List<com.inktone.domain.model.Annotation> = emptyList(),
    selection: State<IntRange?> = NO_RANGE,
    // Registre des blocs de la page lue, seule à porter la sélection et son menu.
    selectionRegistry: VisibleTextRegistry? = null,
    onSelectionChanged: (anchor: Int, focus: Int) -> Unit = { _, _ -> },
    onSelectionCleared: () -> Unit = {},
    onAnnotationTapped: (com.inktone.domain.model.Annotation, androidx.compose.ui.geometry.Rect?) -> Unit = { _, _ -> },
    onDraggingSelectionChanged: (Boolean) -> Unit = {},
) {
    val entries = remember(chapters, textlessPages) { pdfTextEntries(chapters, textlessPages) }
    val currentEntries by rememberUpdatedState(entries)
    fun firstEntryOf(page: Int) = currentEntries.indexOfFirst { it.page == page }.coerceAtLeast(0)

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstEntryOf(currentPageIndex))
    val latestPageIndex by rememberUpdatedState(currentPageIndex)
    val currentOnPageIndexChanged by rememberUpdatedState(onPageIndexChanged)
    val currentOnPageOffsetChanged by rememberUpdatedState(onPageOffsetChanged)
    val currentOnPagesVisible by rememberUpdatedState(onPagesVisible)

    // Page en haut de l'écran, et part de ses éléments déjà dépassés.
    val readingSpot by remember {
        derivedStateOf {
            val entry = currentEntries.getOrNull(listState.firstVisibleItemIndex) ?: return@derivedStateOf 0 to 0f
            val pageEntries = currentEntries.count { it.page == entry.page }
            val before = listState.firstVisibleItemIndex - firstEntryOf(entry.page)
            entry.page to (before.toFloat() / pageEntries).coerceIn(0f, 1f)
        }
    }

    // Pages remontées au Lecteur et pas encore revenues (même garde qu'en continu).
    val reported = remember { ArrayDeque<Int>() }
    var restored by remember { mutableStateOf(false) }
    LaunchedEffect(currentPageIndex) {
        val echo = reported.indexOf(currentPageIndex)
        if (echo >= 0) {
            repeat(echo + 1) { reported.removeFirst() }
            return@LaunchedEffect
        }
        reported.clear()
        if (!restored) {
            restored = true
            val pageEntries = currentEntries.count { it.page == currentPageIndex }
            listState.scrollToItem(firstEntryOf(currentPageIndex) + (initialPageOffset * pageEntries).toInt())
        } else if (readingSpot.first != currentPageIndex) {
            listState.scrollToItem(firstEntryOf(currentPageIndex))
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { readingSpot.first }.drop(1).distinctUntilChanged().collect { page ->
            if (page == latestPageIndex) return@collect
            reported.addLast(page)
            if (reported.size > MAX_PENDING_REPORTS) reported.removeFirst()
            currentOnPageIndexChanged(page)
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { readingSpot }.drop(1).collectLatest { (_, progress) ->
            delay(GESTURE_SETTLE_MS)
            currentOnPageOffsetChanged(progress)
        }
    }
    // Le texte des pages visibles et de leurs voisines est demandé au Lecteur.
    LaunchedEffect(Unit) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo.mapNotNull { currentEntries.getOrNull(it.index)?.page }
            if (visible.isEmpty()) null else (visible.min() - 1).coerceAtLeast(0)..visible.max() + 1
        }.distinctUntilChanged().collect { range -> range?.let(currentOnPagesVisible) }
    }
    // Pendant la narration, la phrase lue reste à l'écran.
    val blockIndex = narratedBlockIndex.value
    LaunchedEffect(isPlaying, currentPageIndex, blockIndex) {
        if (!isPlaying || blockIndex == null) return@LaunchedEffect
        val target = currentEntries.indexOfFirst {
            it is PdfTextEntry.Block && it.page == currentPageIndex && it.index == blockIndex
        }
        if (target < 0 || listState.layoutInfo.visibleItemsInfo.any { it.index == target }) return@LaunchedEffect
        if (reduceMotion) listState.scrollToItem(target) else listState.animateScrollToItem(target)
    }
    LaunchedEffect(pageTurnRequests, reduceMotion) {
        pageTurnRequests.collectLatest { delta ->
            val distance = delta * listState.layoutInfo.viewportSize.height * VOLUME_SCROLL_SHARE
            if (reduceMotion) listState.scrollBy(distance) else listState.animateScrollBy(distance)
        }
    }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        contentPadding = PaddingValues(margin),
    ) {
        items(entries, key = { it.key }) { entry ->
            when (entry) {
                is PdfTextEntry.Marker -> Text(
                    positionText(isFixedPage = true, chapterIndex = entry.page).resolve(),
                    color = markerColor,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(vertical = InkToneSpacing.lg),
                )
                is PdfTextEntry.Block -> {
                    val isCurrentPage = entry.page == currentPageIndex
                    CompositionLocalProvider(LocalVisibleTextRegistry provides selectionRegistry.takeIf { isCurrentPage }) {
                        BookBlockItem(
                            block = entry.block,
                            baseTextStyle = textStyle,
                            chapterIndex = entry.page,
                            annotations = annotations,
                            highlightedRange = if (isCurrentPage) highlightedRange else NO_RANGE,
                            wordHighlightColor = wordHighlightColor,
                            narratedSentenceRange = if (isCurrentPage) narratedSentenceRange else NO_RANGE,
                            narrationColors = narrationColors,
                            reduceMotion = reduceMotion,
                            freeSelectedRange = if (isCurrentPage) selection else NO_RANGE,
                            onFreeSelectionChanged = { anchor, focus ->
                                // Mot choisi sur une autre page : elle devient la page lue, sans que la vue saute.
                                if (!isCurrentPage) {
                                    reported.addLast(entry.page)
                                    currentOnPageIndexChanged(entry.page)
                                }
                                onSelectionChanged(anchor, focus)
                            },
                            onFreeSelectionCleared = onSelectionCleared,
                            onClick = onTap,
                            onAnnotationTapped = onAnnotationTapped,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                is PdfTextEntry.Textless -> Text(
                    stringResource(R.string.pdf_textless_page),
                    color = markerColor,
                    style = MaterialTheme.typography.bodySmall,
                )
                // Une page d'attente occupe environ un écran : un défilement rapide
                // ne fait pas défiler des dizaines de pages vides d'un coup.
                is PdfTextEntry.Pending -> androidx.compose.foundation.layout.Spacer(
                    Modifier.fillMaxWidth().heightIn(min = PENDING_PAGE_HEIGHT),
                )
            }
        }
    }
    // Poignées de la sélection, comme en défilement EPUB.
    if (selectionRegistry != null) {
        SelectionHandlesOverlay(
            registry = selectionRegistry,
            listState = listState,
            selection = selection.value,
            onSelectionChanged = onSelectionChanged,
            onDraggingChanged = onDraggingSelectionChanged,
        )
    }
    }
}

private val NO_RANGE: State<IntRange?> = mutableStateOf(null)
private val PENDING_PAGE_HEIGHT = 400.dp
private const val VOLUME_SCROLL_SHARE = 0.9f
private const val MAX_PENDING_REPORTS = 16

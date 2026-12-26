package com.inktone.feature.reader

import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import com.inktone.feature.reader.selection.SelectionHandle
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.inktone.domain.model.FixedPageLink
import com.inktone.domain.model.PageTapZones
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import java.nio.ByteBuffer

/**
 * Rendu d'un PDF page par page, sans reflow (ADR-017). [pageSize] et
 * [renderRegion] viennent du ViewModel : ce composant ne connaît ni PDFium ni
 * `infrastructure/parser` (Blueprint §4.7).
 *
 * Au repos, la page entière est rendue à sa taille affichée. Zoomée, elle reste
 * en fond et la région visible, rendue à la résolution de l'écran, la recouvre.
 */
@Composable
internal fun FixedPageContent(
    pageCount: Int,
    currentPageIndex: Int,
    onPageIndexChanged: (Int) -> Unit,
    onPageOffsetChanged: (Float) -> Unit,
    pageSize: suspend (pageIndex: Int) -> FixedPageSize?,
    renderRegion: suspend (pageIndex: Int, region: FixedPageRegion, target: ByteBuffer) -> Boolean,
    pageColors: (pageIndex: Int) -> PdfPageColors,
    reduceMotion: Boolean,
    // Clé des effets de rendu : le document s'ouvre après la première composition,
    // et une page demandée trop tôt ne serait jamais redemandée.
    isRenderReady: Boolean,
    modifier: Modifier = Modifier,
    cropsMargins: Boolean = false,
    continuous: Boolean = false,
    spreads: Boolean = false,
    /** Pages tournées de droite à gauche ; sans effet en défilement continu. */
    rightToLeft: Boolean = false,
    initialPageOffset: Float = 0f,
    onTap: () -> Unit = {},
    pageTurnRequests: Flow<Int> = emptyFlow(),
    /** Zones d'appui qui tournent la page en mode pages ; sans effet en défilement continu. */
    tapZones: PageTapZones = PageTapZones.EDGES,
    pageLinks: suspend (pageIndex: Int) -> List<FixedPageLink> = { emptyList() },
    onLinkTapped: (FixedPageLink) -> Unit = {},
    marksInput: PdfTextMarksInput = PdfTextMarksInput(-1, null, emptyList(), Color.Transparent, Color.Transparent),
    textActions: PdfTextActions = PdfTextActions.None,
    narration: PdfNarration? = null,
) {
    if (pageCount <= 0) return

    val currentPageSize by rememberUpdatedState(pageSize)
    val currentRenderRegion by rememberUpdatedState(renderRegion)
    val currentPageLinks by rememberUpdatedState(pageLinks)
    val bitmaps = remember(isRenderReady, cropsMargins, pageCount) {
        FixedPageBitmaps(
            pageCount = pageCount,
            cropsMargins = cropsMargins,
            pageSize = { currentPageSize(it) },
            renderRegion = { page, region, target -> currentRenderRegion(page, region, target) },
            pageLinks = { currentPageLinks(it) },
        )
    }

    val currentTextActions by rememberUpdatedState(textActions)
    val marks = remember(bitmaps) { PdfPageTextMarks { page, start, end -> currentTextActions.textAreas(page, start, end) } }

    if (continuous) {
        ContinuousFixedPages(
            pageCount = pageCount,
            currentPageIndex = currentPageIndex,
            initialPageOffset = initialPageOffset,
            onPageIndexChanged = onPageIndexChanged,
            onPageOffsetChanged = onPageOffsetChanged,
            bitmaps = bitmaps,
            pageColors = pageColors,
            reduceMotion = reduceMotion,
            isRenderReady = isRenderReady,
            onTap = onTap,
            pageTurnRequests = pageTurnRequests,
            modifier = modifier,
            onLinkTapped = onLinkTapped,
            marks = marks,
            marksInput = marksInput,
            textActions = textActions,
            narration = narration,
        )
    } else {
        PagedFixedPages(
            pageCount, currentPageIndex, onPageIndexChanged, onPageOffsetChanged, bitmaps, pageColors,
            reduceMotion, isRenderReady, onTap, pageTurnRequests, modifier, spreads, onLinkTapped,
            marks, marksInput, textActions, narration, tapZones, rightToLeft,
        )
    }
}

/**
 * Une page à la fois, tournée d'un glissement horizontal ; avec [spreads] et en
 * paysage, deux pages côte à côte comme un livre ouvert, couverture seule.
 */
@Composable
private fun PagedFixedPages(
    pageCount: Int,
    currentPageIndex: Int,
    onPageIndexChanged: (Int) -> Unit,
    onPageOffsetChanged: (Float) -> Unit,
    bitmaps: FixedPageBitmaps,
    pageColors: (pageIndex: Int) -> PdfPageColors,
    reduceMotion: Boolean,
    isRenderReady: Boolean,
    onTap: () -> Unit,
    pageTurnRequests: Flow<Int>,
    modifier: Modifier,
    spreads: Boolean,
    onLinkTapped: (FixedPageLink) -> Unit,
    marks: PdfPageTextMarks,
    marksInput: PdfTextMarksInput,
    textActions: PdfTextActions,
    narration: PdfNarration?,
    tapZones: PageTapZones,
    rightToLeft: Boolean,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val layout = remember(pageCount, spreads, maxWidth > maxHeight) {
            PageSpreads(pageCount, spreads && maxWidth > maxHeight)
        }
        // Recréé quand la disposition change (rotation) : ses index ne désignent plus les mêmes pages.
        key(layout) {
            SpreadPager(
                layout, currentPageIndex, onPageIndexChanged, onPageOffsetChanged, bitmaps, pageColors,
                reduceMotion, isRenderReady, onTap, pageTurnRequests, onLinkTapped, marks, marksInput, textActions, narration,
                tapZones, rightToLeft,
            )
        }
    }
}

@Composable
private fun SpreadPager(
    layout: PageSpreads,
    currentPageIndex: Int,
    onPageIndexChanged: (Int) -> Unit,
    onPageOffsetChanged: (Float) -> Unit,
    bitmaps: FixedPageBitmaps,
    pageColors: (pageIndex: Int) -> PdfPageColors,
    reduceMotion: Boolean,
    isRenderReady: Boolean,
    onTap: () -> Unit,
    pageTurnRequests: Flow<Int>,
    onLinkTapped: (FixedPageLink) -> Unit,
    marks: PdfPageTextMarks,
    marksInput: PdfTextMarksInput,
    textActions: PdfTextActions,
    narration: PdfNarration?,
    tapZones: PageTapZones,
    rightToLeft: Boolean,
) {
    val pagerState = rememberPagerState(initialPage = layout.spreadOf(currentPageIndex).coerceIn(0, layout.count - 1)) {
        layout.count
    }

    // Remonté par la page active ; toutes les pages du pager ont le même viewport.
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    // Pré-rend les pages des planches voisines de la planche établie. `settledPage`,
    // pas `currentPage` : attendre l'immobilité évite de concurrencer le rendu actif.
    LaunchedEffect(bitmaps, pagerState.settledPage, viewport, isRenderReady) {
        if (!isRenderReady || viewport == IntSize.Zero) return@LaunchedEffect
        val settled = pagerState.settledPage
        for (neighbor in listOf(settled + 1, settled - 1)) {
            if (neighbor !in 0 until layout.count) continue
            for (page in layout.pagesOf(neighbor)) {
                bitmaps.size(page)?.let { bitmaps.page(page, it, viewport.toSize()) }
            }
        }
    }

    // Meme garde que le mode SCROLL/PAGED existant (isProgrammaticScroll,
    // voir ReaderScreen) : une navigation programmatique (table des
    // matieres, reprise de lecture, recherche) ne doit pas etre reprise
    // comme un geste utilisateur par l'effet symetrique ci-dessous.
    var isProgrammaticPageChange by remember { mutableStateOf(false) }

    LaunchedEffect(currentPageIndex) {
        val target = layout.spreadOf(currentPageIndex)
        if (pagerState.currentPage != target && target in 0 until layout.count) {
            isProgrammaticPageChange = true
            try {
                if (reduceMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
            } finally {
                isProgrammaticPageChange = false
            }
        }
    }

    // La planche qui contient déjà la page du Lecteur ne la lui renvoie pas : la
    // narration de la page de droite ne repart pas au début de celle de gauche.
    LaunchedEffect(pagerState.currentPage) {
        if (!isProgrammaticPageChange && currentPageIndex !in layout.pagesOf(pagerState.currentPage)) {
            onPageIndexChanged(layout.pagesOf(pagerState.currentPage).first())
        }
    }

    // `targetPage` : deux appuis rapprochés avancent de deux planches, même si
    // l'animation de la première court encore.
    // Tours de page des appuis au bord, joués comme ceux des touches de volume.
    val tapTurns = remember { MutableSharedFlow<Int>(extraBufferCapacity = 8) }
    LaunchedEffect(pageTurnRequests, reduceMotion) {
        merge(pageTurnRequests, tapTurns).collectLatest { delta ->
            val target = (pagerState.targetPage + delta).coerceIn(0, layout.count - 1)
            if (reduceMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
        }
    }

    // Position du dernier appui dans la planche entière : en double page, les bords sont ceux de
    // l'écran, pas de chaque page.
    val lastDown = remember { floatArrayOf(-1f, -1f) }
    var pagerSize by remember { mutableStateOf(IntSize.Zero) }
    val currentOnTap by rememberUpdatedState(onTap)
    val currentTapZones by rememberUpdatedState(tapZones)
    val currentRightToLeft by rememberUpdatedState(rightToLeft)
    // Une page zoomée garde l'appui pour le menu : son bord n'est pas celui de l'écran.
    val onPageTap: (zoomed: Boolean) -> Unit = remember {
        { zoomed ->
            val delta = if (zoomed) {
                null
            } else {
                pageTurnDeltaAtTap(
                    lastDown[0], lastDown[1], pagerSize.width.toFloat(), pagerSize.height.toFloat(), currentTapZones,
                    currentRightToLeft,
                )
            }
            if (delta == null) currentOnTap() else tapTurns.tryEmit(delta)
        }
    }

    HorizontalPager(
        state = pagerState,
        reverseLayout = rightToLeft,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { pagerSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    lastDown[0] = down.position.x
                    lastDown[1] = down.position.y
                }
            },
    ) { spread ->
        val pages = layout.pagesOf(spread)
        Row(modifier = Modifier.fillMaxSize()) {
            // La première page lue est à droite dans un livre de droite à gauche.
            (if (rightToLeft) pages.asReversed() else pages).forEach { pageIndex ->
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    FixedPage(
                        pageIndex = pageIndex,
                        isActivePage = spread == pagerState.currentPage,
                        colors = pageColors(pageIndex),
                        // Une seule page porte la position dans la planche : la première lue.
                        onPageOffsetChanged = if (pageIndex == pages.first()) onPageOffsetChanged else { _ -> },
                        onTap = onPageTap,
                        onLinkTapped = onLinkTapped,
                        reduceMotion = reduceMotion,
                        bitmaps = bitmaps,
                        isRenderReady = isRenderReady,
                        onViewportChanged = { viewport = it },
                        marks = marks,
                        marksInput = marksInput,
                        textActions = textActions,
                        narration = narration,
                    )
                }
            }
        }
    }
}

/** Rendu net de [region], affiché par-dessus la page entière. */
internal class PageDetail(val image: ImageBitmap, val region: FixedPageRegion)

@Composable
private fun FixedPage(
    pageIndex: Int,
    isActivePage: Boolean,
    colors: PdfPageColors,
    onPageOffsetChanged: (Float) -> Unit,
    onTap: (zoomed: Boolean) -> Unit,
    onLinkTapped: (FixedPageLink) -> Unit,
    reduceMotion: Boolean,
    bitmaps: FixedPageBitmaps,
    isRenderReady: Boolean,
    onViewportChanged: (IntSize) -> Unit,
    marks: PdfPageTextMarks,
    marksInput: PdfTextMarksInput,
    textActions: PdfTextActions,
    narration: PdfNarration?,
) {
    var viewportSizePx by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(isActivePage, viewportSizePx) {
        if (isActivePage && viewportSizePx != IntSize.Zero) onViewportChanged(viewportSizePx)
    }

    val scope = rememberCoroutineScope()
    // Recréé avec `bitmaps` : rogner ou non change la page, son zoom n'a plus de sens.
    val zoomState = remember(bitmaps, pageIndex) {
        FixedPageZoomState(scope, bitmaps.viewport, bitmaps.presumedAspect(pageIndex))
    }
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLinkTapped by rememberUpdatedState(onLinkTapped)
    var links by remember(bitmaps, pageIndex) { mutableStateOf(emptyList<FixedPageLink>()) }
    LaunchedEffect(bitmaps, pageIndex, isRenderReady) {
        if (isRenderReady) links = bitmaps.links(pageIndex)
    }
    val linkSlopPx = with(androidx.compose.ui.platform.LocalDensity.current) { LINK_SLOP.toPx() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val handleRadiusPx = with(density) { HANDLE_RADIUS.toPx() }
    val handleTouchPx = with(density) { HANDLE_TOUCH.toPx() }
    val currentMarksInput by rememberUpdatedState(marksInput)
    val currentActions by rememberUpdatedState(textActions)
    var coordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    fun pageRect() = zoomState.transform.pageRect(zoomState.fitted, zoomState.viewport)
    suspend fun offsetAt(point: Offset): Int? {
        val onPage = bitmaps.frameOf(pageIndex).pagePoint(pageRect(), point)
        return currentActions.textOffsetAt(pageIndex, onPage.x, onPage.y)
    }
    val tapHandler: (Offset) -> Unit = remember(bitmaps, pageIndex) {
        { tap ->
            val annotation = marks.annotationAt(pageIndex, bitmaps.frameOf(pageIndex), pageRect(), tap)
            val link = linkAt(links, bitmaps.frameOf(pageIndex), pageRect(), tap, linkSlopPx)
            val window = coordinates
            when {
                currentMarksInput.selection != null -> currentActions.onSelectionCleared()
                annotation != null && window != null -> currentActions.onAnnotationTapped(
                    annotation.first,
                    Rect(window.localToWindow(annotation.second.topLeft), window.localToWindow(annotation.second.bottomRight)),
                )
                link != null -> currentOnLinkTapped(link)
                else -> currentOnTap(zoomState.transform.isZoomed)
            }
        }
    }
    val longPressHandler: (Offset) -> Unit = remember(bitmaps, pageIndex) {
        { point -> scope.launch { offsetAt(point)?.let { currentActions.onSelectWord(pageIndex, it) } } }
    }
    val handleDrag = remember(bitmaps, pageIndex) {
        PageHandleDrag(
            scope,
            textOffsetAt = { offsetAt(it) },
            currentSelection = { currentMarksInput.selection?.takeIf { currentMarksInput.selectionPage == pageIndex } },
            onSelectionChanged = { anchor, focus -> currentActions.onSelectionChanged(anchor, focus) },
        )
    }
    val handleAt: (Offset) -> SelectionHandle? = remember(bitmaps, pageIndex) {
        { point ->
            if (currentMarksInput.selectionPage != pageIndex) null
            else marks.handleAt(pageIndex, bitmaps.frameOf(pageIndex), pageRect(), point, handleRadiusPx, handleTouchPx)
        }
    }
    val onHandleDrag: (SelectionHandle, Offset?) -> Unit = remember(handleDrag) {
        { handle, position -> handleDrag.onDrag(handle, position, handleRadius = handleRadiusPx) }
    }
    val pageSelection = marksInput.selection?.takeIf { marksInput.selectionPage == pageIndex }
    LaunchedEffect(marks, pageIndex, pageSelection, isRenderReady) {
        if (isRenderReady) marks.refreshSelection(pageIndex, pageSelection)
    }
    LaunchedEffect(marks, pageIndex, marksInput.annotations, isRenderReady) {
        if (isRenderReady) marks.refreshAnnotations(pageIndex, marksInput.annotations)
    }
    LaunchedEffect(marks, pageIndex, narration, isRenderReady) {
        val narrated = narration?.takeIf { it.page == pageIndex && isRenderReady }
        if (narrated == null) {
            marks.refreshNarration(pageIndex, null, null)
            return@LaunchedEffect
        }
        snapshotFlow { narrated.sentence.value to narrated.word.value }
            .collectLatest { (sentence, word) -> marks.refreshNarration(pageIndex, sentence, word) }
    }
    // Menu de la sélection : ses bornes, masquées pendant un glissement de poignée ou de page.
    LaunchedEffect(marks, pageIndex, pageSelection != null) {
        if (pageSelection == null) return@LaunchedEffect
        snapshotFlow {
            val window = coordinates
            val rect = marks.selectionRect(pageIndex, bitmaps.frameOf(pageIndex), pageRect())
            if (handleDrag.isDragging || window == null || rect == null) null
            else Rect(window.localToWindow(rect.topLeft), window.localToWindow(rect.bottomRight))
        }.collect { currentActions.onSelectionBounds(it) }
    }
    val currentOnPageOffsetChanged by rememberUpdatedState(onPageOffsetChanged)

    // Une page quittée perd son zoom : la retrouver figée serait surprenant.
    LaunchedEffect(isActivePage) {
        if (!isActivePage) zoomState.reset()
    }
    var page by remember(bitmaps, pageIndex) { mutableStateOf(bitmaps.cached(pageIndex)?.asImageBitmap()) }
    val pageAlpha = remember(bitmaps, pageIndex) { Animatable(if (page != null) 1f else 0f) }
    var detail by remember(pageIndex, viewportSizePx) { mutableStateOf<PageDetail?>(null) }
    var renderFailed by remember(pageIndex) { mutableStateOf(false) }

    // Une page ordinaire arrive en moins de 100 ms : un indicateur immédiat clignoterait.
    var isSlow by remember(pageIndex) { mutableStateOf(false) }
    LaunchedEffect(pageIndex) {
        delay(SLOW_RENDER_MS)
        isSlow = true
    }

    LaunchedEffect(bitmaps, pageIndex, viewportSizePx, isRenderReady) {
        // Avant la garde : un ancien repli ne doit pas survivre à un document
        // fermé puis rouvert.
        renderFailed = false
        if (viewportSizePx == IntSize.Zero || !isRenderReady) return@LaunchedEffect
        val size = bitmaps.size(pageIndex)
        if (size != null) zoomState.updatePageAspect(bitmaps.displayAspect(pageIndex, size))
        val bitmap = size?.let { bitmaps.page(pageIndex, it, viewportSizePx.toSize()) }
        if (bitmap == null) {
            renderFailed = true
            return@LaunchedEffect
        }
        page = bitmap.asImageBitmap()
        if (reduceMotion) pageAlpha.snapTo(1f) else pageAlpha.animateTo(1f, tween(PAGE_FADE_MS))
    }

    // Une fois le geste stabilisé seulement : rasteriser à chaque image du
    // pincement saturerait le dispatcher PDFium, qui n'a qu'un thread.
    LaunchedEffect(zoomState, isActivePage, viewportSizePx) {
        if (!isActivePage || viewportSizePx == IntSize.Zero) return@LaunchedEffect
        snapshotFlow { zoomState.transform }.drop(1).collectLatest { transform ->
            delay(GESTURE_SETTLE_MS)
            currentOnPageOffsetChanged(transform.verticalProgress(zoomState.fitted, zoomState.viewport))
        }
    }
    LaunchedEffect(bitmaps, zoomState, isActivePage, viewportSizePx, isRenderReady) {
        if (!isActivePage || viewportSizePx == IntSize.Zero || !isRenderReady) return@LaunchedEffect
        snapshotFlow { zoomState.transform }.collectLatest { transform ->
            delay(DETAIL_SETTLE_MS)
            if (!transform.isZoomed) {
                detail = null
                return@collectLatest
            }
            val visible = transform.visibleRegion(zoomState.fitted, zoomState.viewport, margin = 0f)
            if (visible == null || detail?.region?.covers(visible) == true) return@collectLatest
            val region = transform.visibleRegion(zoomState.fitted, zoomState.viewport) ?: return@collectLatest
            // Un échec laisse la page entière affichée, seulement moins nette.
            bitmaps.detail(pageIndex, region)?.let { detail = PageDetail(it.asImageBitmap(), region) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Zoomée, la page déborde de sa case : elle ne doit pas recouvrir
            // sa voisine pendant un passage de page.
            .clipToBounds()
            .onSizeChanged {
                viewportSizePx = it
                zoomState.updateViewport(it.toSize())
            }
            .onGloballyPositioned { coordinates = it }
            // Loupe sur le texte visé pendant le glissement d'une poignée, comme en EPUB.
            .magnifier(sourceCenter = { handleDrag.target ?: Offset.Unspecified })
            .fixedPageGestures(zoomState, reduceMotion, tapHandler, longPressHandler, handleAt, onHandleDrag),
        contentAlignment = Alignment.Center,
    ) {
        if (renderFailed) {
            UnreadablePage(colors)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val pageRect = zoomState.transform.pageRect(zoomState.fitted, zoomState.viewport)
                // La feuille, à la bonne place et à la couleur du thème, précède le rendu.
                if (page == null || pageAlpha.value < 1f) drawRect(colors.paper, pageRect.topLeft, pageRect.size)
                page?.let { drawImage(it, pageRect, colors.filter, pageAlpha.value) }
                detail?.let { drawImage(it.image, it.region.placedIn(pageRect), colors.filter, alpha = 1f) }
                marks.draw(
                    this, pageIndex, bitmaps.frameOf(pageIndex), pageRect, marksInput, handleRadiusPx,
                    narration?.colors?.takeIf { narration.page == pageIndex },
                    paper = colors.paper,
                )
            }
            if (page == null && isSlow) {
                CircularProgressIndicator(
                    color = colors.ink.copy(alpha = 0.4f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

/** Dessine [image] étirée sur [destination], au pixel fractionnaire près. */
internal fun DrawScope.drawImage(image: ImageBitmap, destination: Rect, filter: ColorFilter?, alpha: Float) {
    withTransform({
        translate(destination.left, destination.top)
        scale(destination.width / image.width, destination.height / image.height, pivot = Offset.Zero)
    }) {
        drawImage(image, colorFilter = filter, alpha = alpha)
    }
}

/** Emplacement de la région quand sa page occupe [page], même à un autre zoom que celui de son rendu. */
internal fun FixedPageRegion.placedIn(page: Rect): Rect {
    val scaleX = page.width / pageWidthPx
    val scaleY = page.height / pageHeightPx
    return Rect(
        Offset(page.left + left * scaleX, page.top + top * scaleY),
        Size(widthPx * scaleX, heightPx * scaleY),
    )
}

/** Repli d'une page qui ne se rend pas (corrompue, mémoire insuffisante). */
@Composable
private fun UnreadablePage(colors: PdfPageColors) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.pdf_unreadable_title),
            color = colors.ink,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.pdf_unreadable_message),
            color = colors.ink.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = InkToneSpacing.sm),
        )
    }
}

/** Immobilité à attendre avant d'enregistrer la position dans la page. */
/** Marge autour d'un lien : un doigt posé à côté le suit quand même. */
internal val LINK_SLOP = 6.dp

/** Poignées de sélection : même cercle qu'en EPUB, cible tactile de 48 dp. */
internal val HANDLE_RADIUS = 11.dp
internal val HANDLE_TOUCH = 24.dp

internal const val GESTURE_SETTLE_MS = 250L

/** Immobilité à attendre avant de rendre la région visible. */
internal const val DETAIL_SETTLE_MS = 120L

private const val PAGE_FADE_MS = 150

/** Attente au-delà de laquelle un indicateur apparaît sur la feuille. */
private const val SLOW_RENDER_MS = 400L

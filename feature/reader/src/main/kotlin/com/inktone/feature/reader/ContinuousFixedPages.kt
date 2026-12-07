package com.inktone.feature.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.inktone.domain.model.FixedPageLink
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Pages les unes sous les autres, défilées verticalement ; le zoom vaut pour tout
 * le document, d'une page à l'autre (PDF à deux colonnes, petites polices).
 */
@Composable
internal fun ContinuousFixedPages(
    pageCount: Int,
    currentPageIndex: Int,
    initialPageOffset: Float,
    onPageIndexChanged: (Int) -> Unit,
    onPageOffsetChanged: (Float) -> Unit,
    bitmaps: FixedPageBitmaps,
    pageColors: (pageIndex: Int) -> PdfPageColors,
    reduceMotion: Boolean,
    isRenderReady: Boolean,
    onTap: () -> Unit,
    pageTurnRequests: Flow<Int>,
    modifier: Modifier,
    onLinkTapped: (FixedPageLink) -> Unit = {},
    marks: PdfPageTextMarks = remember { PdfPageTextMarks { _, _, _ -> emptyList() } },
    marksInput: PdfTextMarksInput = PdfTextMarksInput(-1, null, emptyList(), Color.Transparent, Color.Transparent),
    textActions: PdfTextActions = PdfTextActions.None,
    narration: PdfNarration? = null,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gap = with(density) { PAGE_GAP.toPx() }
    var viewport by remember { mutableStateOf(Size.Zero) }
    // Ratio affiché de chaque page connue ; les autres prennent celui d'une page déjà vue.
    val aspects = remember(bitmaps) { mutableStateMapOf<Int, Float>() }
    val layout = ContinuousLayout(viewport, pageCount, gap) { aspects[it] ?: bitmaps.presumedAspect(it) }
    var position by remember(bitmaps) { mutableStateOf(ContinuousPosition(page = currentPageIndex)) }
    val currentLayout by rememberUpdatedState(layout)
    val pages = remember(bitmaps) { mutableStateMapOf<Int, ImageBitmap>() }
    val failed = remember(bitmaps) { mutableStateMapOf<Int, Boolean>() }
    val details = remember(bitmaps) { mutableStateMapOf<Int, PageDetail>() }
    val links = remember(bitmaps) { mutableStateMapOf<Int, List<FixedPageLink>>() }
    val scope = rememberCoroutineScope()
    var motion by remember { mutableStateOf<Job?>(null) }
    val currentOnPageIndexChanged by rememberUpdatedState(onPageIndexChanged)
    val latestPageIndex by rememberUpdatedState(currentPageIndex)
    val currentOnPageOffsetChanged by rememberUpdatedState(onPageOffsetChanged)

    fun update(transform: (ContinuousPosition) -> ContinuousPosition) {
        if (viewport != Size.Zero) position = transform(position)
    }

    // Pages remontées au Lecteur et pas encore revenues : un écho en retard d'une page
    // franchie en défilant ne doit pas ramener la vue en arrière.
    val reported = remember { ArrayDeque<Int>() }
    var restored by remember(bitmaps) { mutableStateOf(false) }
    LaunchedEffect(viewport, currentPageIndex) {
        if (viewport == Size.Zero) return@LaunchedEffect
        val echo = reported.indexOf(currentPageIndex)
        if (echo >= 0) {
            repeat(echo + 1) { reported.removeFirst() }
            return@LaunchedEffect
        }
        reported.clear()
        if (!restored) {
            restored = true
            position = position.at(currentPageIndex, initialPageOffset, layout)
        } else if (position.readingPage(layout) != currentPageIndex) {
            motion?.cancel()
            position = position.at(currentPageIndex, 0f, layout)
        }
    }
    LaunchedEffect(bitmaps) {
        snapshotFlow { position.readingPage(currentLayout) }.drop(1).distinctUntilChanged().collect { page ->
            // La page où le Lecteur est déjà (la vue l'a suivie) : la lui renvoyer
            // relancerait la narration au début de la page.
            if (page == latestPageIndex) return@collect
            reported.addLast(page)
            if (reported.size > MAX_PENDING_REPORTS) reported.removeFirst()
            currentOnPageIndexChanged(page)
        }
    }
    LaunchedEffect(bitmaps) {
        snapshotFlow { position }.drop(1).collectLatest {
            delay(GESTURE_SETTLE_MS)
            currentOnPageOffsetChanged(it.readingProgress(currentLayout))
        }
    }

    // Pages visibles et leurs voisines : ratio, puis rendu à la largeur du viewport.
    // Dérivé : la liste ne change qu'au passage d'une page, pas à chaque image du défilement.
    val visible by remember(bitmaps) { derivedStateOf { position.visiblePages(currentLayout).map { it.index } } }
    LaunchedEffect(bitmaps, visible, viewport.width, isRenderReady) {
        if (!isRenderReady || viewport == Size.Zero) return@LaunchedEffect
        if (visible.isEmpty()) return@LaunchedEffect
        val wanted = (visible.first() - 1..visible.last() + 1).filter { it in 0 until pageCount }
        pages.keys.filter { it !in wanted }.forEach { pages.remove(it) }
        for (index in wanted) {
            if (index in pages || failed[index] == true) continue
            val size = bitmaps.size(index)
            if (size == null) {
                failed[index] = true
                continue
            }
            aspects[index] = bitmaps.displayAspect(index, size)
            links[index] = bitmaps.links(index)
            val bitmap = bitmaps.page(index, size, Size(viewport.width, viewport.width * TALL_PAGE_LIMIT))
            if (bitmap != null) pages[index] = bitmap.asImageBitmap() else failed[index] = true
        }
    }
    // Zoomé, la partie visible de chaque page est rendue nette une fois le geste posé.
    LaunchedEffect(bitmaps, viewport, isRenderReady) {
        if (!isRenderReady || viewport == Size.Zero) return@LaunchedEffect
        snapshotFlow { position }.collectLatest { current ->
            delay(DETAIL_SETTLE_MS)
            if (!current.isZoomed) {
                details.clear()
                return@collectLatest
            }
            val placed = current.visiblePages(currentLayout)
            details.keys.filter { key -> placed.none { it.index == key } }.forEach { details.remove(it) }
            for (page in placed) {
                val visibleNow = visibleRegionOf(page.rect, viewport, margin = 0f) ?: continue
                if (details[page.index]?.region?.covers(visibleNow) == true) continue
                val region = visibleRegionOf(page.rect, viewport) ?: continue
                bitmaps.detail(page.index, region)?.let { details[page.index] = PageDetail(it.asImageBitmap(), region) }
            }
        }
    }

    LaunchedEffect(pageTurnRequests, reduceMotion) {
        pageTurnRequests.collectLatest { delta ->
            motion?.cancel()
            val distance = -delta * viewport.height * VOLUME_SCROLL_SHARE
            if (reduceMotion) {
                update { it.panned(Offset(0f, distance), currentLayout) }
                return@collectLatest
            }
            var done = 0f
            Animatable(0f).animateTo(distance, tween(VOLUME_SCROLL_MS)) {
                val step = value - done
                done = value
                update { it.panned(Offset(0f, step), currentLayout) }
            }
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val unreadableStyle = MaterialTheme.typography.bodyMedium
    val unreadableLabel = stringResource(R.string.pdf_unreadable_title)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLinkTapped by rememberUpdatedState(onLinkTapped)
    val linkSlopPx = with(density) { LINK_SLOP.toPx() }
    val handleRadiusPx = with(density) { HANDLE_RADIUS.toPx() }
    val handleTouchPx = with(density) { HANDLE_TOUCH.toPx() }
    val currentMarksInput by rememberUpdatedState(marksInput)
    val currentActions by rememberUpdatedState(textActions)
    var coordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    fun placedAt(point: Offset) = position.visiblePages(currentLayout).firstOrNull { point in it.rect }
    fun selectedPlaced() = position.visiblePages(currentLayout).firstOrNull { it.index == currentMarksInput.selectionPage }
    suspend fun offsetAt(placed: PlacedPage, point: Offset): Int? {
        val onPage = bitmaps.frameOf(placed.index).pagePoint(placed.rect, point)
        return currentActions.textOffsetAt(placed.index, onPage.x, onPage.y)
    }
    val handleDrag = remember(bitmaps) {
        PageHandleDrag(
            scope,
            textOffsetAt = { point -> selectedPlaced()?.let { offsetAt(it, point) } },
            currentSelection = { currentMarksInput.selection },
            onSelectionChanged = { anchor, focus -> currentActions.onSelectionChanged(anchor, focus) },
        )
    }
    // Texte marqué des pages visibles : sélection et annotations.
    LaunchedEffect(marks, visible, marksInput.selectionPage, marksInput.selection, isRenderReady) {
        if (!isRenderReady) return@LaunchedEffect
        for (index in visible) {
            marks.refreshSelection(index, marksInput.selection?.takeIf { index == marksInput.selectionPage })
        }
    }
    LaunchedEffect(marks, visible, marksInput.annotations, isRenderReady) {
        if (!isRenderReady) return@LaunchedEffect
        for (index in visible) marks.refreshAnnotations(index, marksInput.annotations)
    }
    LaunchedEffect(marks, narration, isRenderReady) {
        val narrated = narration?.takeIf { isRenderReady } ?: return@LaunchedEffect
        snapshotFlow { narrated.sentence.value to narrated.word.value }
            .collectLatest { (sentence, word) -> marks.refreshNarration(narrated.page, sentence, word) }
    }
    LaunchedEffect(marks, marksInput.selection != null) {
        if (marksInput.selection == null) return@LaunchedEffect
        snapshotFlow {
            val window = coordinates
            val placed = selectedPlaced()
            val rect = placed?.let { marks.selectionRect(it.index, bitmaps.frameOf(it.index), it.rect) }
            if (handleDrag.isDragging || window == null || rect == null) null
            else Rect(window.localToWindow(rect.topLeft), window.localToWindow(rect.bottomRight))
        }.collect { currentActions.onSelectionBounds(it) }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewport = it.toSize() }
            .onGloballyPositioned { coordinates = it }
            // Loupe sur le texte visé pendant le glissement d'une poignée, comme en EPUB.
            .magnifier(sourceCenter = { handleDrag.target ?: Offset.Unspecified })
            .pointerInput(bitmaps, reduceMotion) {
                detectTapGestures(
                    onTap = { tap ->
                        val placed = placedAt(tap)
                        val annotation = placed?.let { marks.annotationAt(it.index, bitmaps.frameOf(it.index), it.rect, tap) }
                        val link = placed?.let {
                            linkAt(links[it.index].orEmpty(), bitmaps.frameOf(it.index), it.rect, tap, linkSlopPx)
                        }
                        val window = coordinates
                        when {
                            currentMarksInput.selection != null -> currentActions.onSelectionCleared()
                            annotation != null && window != null -> currentActions.onAnnotationTapped(
                                annotation.first,
                                Rect(window.localToWindow(annotation.second.topLeft), window.localToWindow(annotation.second.bottomRight)),
                            )
                            link != null -> currentOnLinkTapped(link)
                            else -> currentOnTap()
                        }
                    },
                    onLongPress = { point ->
                        val placed = placedAt(point) ?: return@detectTapGestures
                        scope.launch {
                            val offset = offsetAt(placed, point) ?: return@launch
                            // Page choisie ailleurs que la page lue : elle le devient, sans que la vue saute.
                            if (placed.index != latestPageIndex) reported.addLast(placed.index)
                            currentActions.onSelectWord(placed.index, offset)
                        }
                    },
                    onDoubleTap = { tap ->
                        motion?.cancel()
                        val start = position
                        val target = start.doubleTapTarget(tap, currentLayout)
                        if (reduceMotion) {
                            update { target }
                        } else {
                            motion = scope.launch {
                                Animatable(start.scale).animateTo(target.scale, tween(DOUBLE_TAP_MS)) {
                                    update { start.zoomed(value / start.scale, tap, Offset.Zero, currentLayout) }
                                }
                            }
                        }
                    },
                )
            }
            .pointerInput(bitmaps, reduceMotion) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    motion?.cancel()
                    val selected = selectedPlaced()
                    val handle = selected?.let {
                        marks.handleAt(it.index, bitmaps.frameOf(it.index), it.rect, down.position, handleRadiusPx, handleTouchPx)
                    }
                    if (handle != null) {
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.pressed }?.let { handleDrag.onDrag(handle, it.position, handleRadiusPx) }
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        handleDrag.onDrag(handle, null, 0f)
                        return@awaitEachGesture
                    }
                    val tracker = VelocityTracker().apply { addPointerInputChange(down) }
                    var moved = Offset.Zero
                    var dragging = false
                    var pinched = false
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            pinched = true
                            update { it.zoomed(event.calculateZoom(), event.calculateCentroid(), event.calculatePan(), currentLayout) }
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1) {
                            tracker.addPointerInputChange(pressed.first())
                            val pan = event.calculatePan()
                            if (!dragging) {
                                moved += pan
                                dragging = moved.getDistance() > viewConfiguration.touchSlop
                                if (dragging) update { it.panned(moved, currentLayout) }
                            } else {
                                update { it.panned(pan, currentLayout) }
                            }
                            if (dragging) event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    // Pas d'élan après un pincement : les doigts ne se lèvent jamais ensemble.
                    if (dragging && !pinched && !reduceMotion) {
                        val velocity = tracker.calculateVelocity()
                        motion = scope.launch {
                            var previous = Offset.Zero
                            Animatable(Offset.Zero, Offset.VectorConverter)
                                .animateDecay(Offset(velocity.x, velocity.y), splineBasedDecay(this@awaitEachGesture)) {
                                    val step = value - previous
                                    previous = value
                                    update { it.panned(step, currentLayout) }
                                }
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            for (placed in position.visiblePages(layout)) {
                val colors = pageColors(placed.index)
                drawRect(colors.paper, placed.rect.topLeft, placed.rect.size)
                pages[placed.index]?.let { drawImage(it, placed.rect, colors.filter, alpha = 1f) }
                details[placed.index]?.let { drawImage(it.image, it.region.placedIn(placed.rect), colors.filter, alpha = 1f) }
                marks.draw(
                    this, placed.index, bitmaps.frameOf(placed.index), placed.rect, marksInput, handleRadiusPx,
                    narration?.colors?.takeIf { narration.page == placed.index },
                    paper = colors.paper,
                )
                if (failed[placed.index] == true) {
                    val text = textMeasurer.measure(unreadableLabel, unreadableStyle.copy(color = colors.ink))
                    drawText(
                        text,
                        topLeft = Offset(
                            placed.rect.center.x - text.size.width / 2f,
                            placed.rect.center.y - text.size.height / 2f,
                        ),
                    )
                }
            }
        }
    }
}

private val PAGE_GAP = 8.dp

/** Hauteur maximale d'une page rapportée à sa largeur : au-delà, le format n'est pas une page. */
private const val TALL_PAGE_LIMIT = 100f

/** Part du viewport parcourue par une touche de volume : une ligne ou deux restent en repère. */
private const val VOLUME_SCROLL_SHARE = 0.9f
private const val VOLUME_SCROLL_MS = 250
private const val DOUBLE_TAP_MS = 250
private const val MAX_PENDING_REPORTS = 16

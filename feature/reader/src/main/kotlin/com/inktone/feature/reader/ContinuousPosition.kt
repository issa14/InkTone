package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/**
 * Pages d'un PDF les unes sous les autres, chacune à la largeur du viewport à
 * zoom 1. Hauteurs en pixels de document (zoom 1).
 */
internal class ContinuousLayout(
    val viewport: Size,
    val pageCount: Int,
    private val gap: Float,
    private val aspectOf: (pageIndex: Int) -> Float,
) {
    fun height(pageIndex: Int): Float = viewport.width / aspectOf(pageIndex)

    /** Page et intervalle qui la suit. */
    fun span(pageIndex: Int): Float = height(pageIndex) + gap
}

/** Page visible et sa place dans le viewport. */
internal data class PlacedPage(val index: Int, val rect: Rect)

/**
 * Position dans le document : le haut du viewport est à [offset] pixels de document
 * sous le haut de la page [page]. Ancrée sur une page, elle ne bouge pas quand la
 * hauteur d'une page plus haut devient connue. [offsetX] décale le document zoomé,
 * 0 le centre.
 */
internal data class ContinuousPosition(
    val page: Int = 0,
    val offset: Float = 0f,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
) {
    val isZoomed: Boolean get() = scale > ZOOMED_THRESHOLD

    /** Hauteur de document visible. */
    private fun visibleHeight(layout: ContinuousLayout) = layout.viewport.height / scale

    fun panned(delta: Offset, layout: ContinuousLayout): ContinuousPosition =
        copy(offset = offset - delta.y / scale, offsetX = offsetX + delta.x).normalized(layout)

    fun zoomed(zoom: Float, focus: Offset, pan: Offset, layout: ContinuousLayout): ContinuousPosition {
        val newScale = (scale * zoom).coerceIn(1f, MAX_PAGE_SCALE)
        val half = layout.viewport.width / 2f
        // Point du document sous les doigts, gardé sous eux.
        val documentX = (focus.x - half - offsetX) / scale + half
        val documentY = offset + focus.y / scale
        return ContinuousPosition(
            page = page,
            offset = documentY - focus.y / newScale,
            scale = newScale,
            offsetX = focus.x - half - (documentX - half) * newScale,
        ).panned(pan, layout)
    }

    /** Double appui : retour à la largeur si zoomé, sinon [DOUBLE_TAP_SCALE] autour du point touché. */
    fun doubleTapTarget(tap: Offset, layout: ContinuousLayout): ContinuousPosition =
        zoomed((if (isZoomed) 1f else DOUBLE_TAP_SCALE) / scale, tap, Offset.Zero, layout)

    /** Haut de la page [pageIndex] (plus [fraction] de sa hauteur) en haut du viewport. */
    fun at(pageIndex: Int, fraction: Float, layout: ContinuousLayout): ContinuousPosition =
        copy(page = pageIndex.coerceIn(0, layout.pageCount - 1), offset = 0f)
            .let { it.copy(offset = fraction.coerceIn(0f, 1f) * layout.height(it.page)) }
            .normalized(layout)

    /** Ramène l'ancre sur la page qui contient le haut du viewport, dans les bornes du document. */
    fun normalized(layout: ContinuousLayout): ContinuousPosition {
        if (layout.pageCount <= 0) return this
        var page = page.coerceIn(0, layout.pageCount - 1)
        var offset = offset
        while (offset < 0f && page > 0) {
            page--
            offset += layout.span(page)
        }
        while (offset >= layout.span(page) && page < layout.pageCount - 1) {
            offset -= layout.span(page)
            page++
        }
        offset = offset.coerceAtLeast(0f)
        // Pas au-delà de la fin : le bas de la dernière page reste au bas du viewport.
        var below = layout.height(page) - offset
        var next = page + 1
        while (below < visibleHeight(layout) && next < layout.pageCount) {
            below += layout.span(next - 1) - layout.height(next - 1) + layout.height(next)
            next++
        }
        if (below < visibleHeight(layout)) {
            offset -= visibleHeight(layout) - below
            while (offset < 0f && page > 0) {
                page--
                offset += layout.span(page)
            }
            offset = offset.coerceAtLeast(0f)
        }
        val maxX = (layout.viewport.width * (scale - 1f) / 2f).coerceAtLeast(0f)
        return copy(page = page, offset = offset, offsetX = offsetX.coerceIn(-maxX, maxX))
    }

    /** Pages au moins en partie visibles, de haut en bas. */
    fun visiblePages(layout: ContinuousLayout): List<PlacedPage> {
        val width = layout.viewport.width * scale
        val left = layout.viewport.width / 2f + offsetX - width / 2f
        val pages = mutableListOf<PlacedPage>()
        var top = -offset * scale
        var index = page
        while (index < layout.pageCount && top < layout.viewport.height) {
            pages += PlacedPage(index, Rect(Offset(left, top), Size(width, layout.height(index) * scale)))
            top += layout.span(index) * scale
            index++
        }
        return pages
    }

    /** Page lue : celle qui occupe le tiers haut du viewport, là où l'œil reprend sa lecture. */
    fun readingPage(layout: ContinuousLayout): Int = readingSpot(layout).first

    /** Part de la page lue au-dessus du point de lecture, 0 en haut. */
    fun readingProgress(layout: ContinuousLayout): Float = readingSpot(layout).second

    private fun readingSpot(layout: ContinuousLayout): Pair<Int, Float> {
        val line = layout.viewport.height * READING_LINE
        val pages = visiblePages(layout)
        val placed = pages.firstOrNull { line < it.rect.bottom + GAP_TOLERANCE } ?: pages.lastOrNull() ?: return page to 0f
        return placed.index to ((line - placed.rect.top) / placed.rect.height).coerceIn(0f, 1f)
    }

    private companion object {
        const val READING_LINE = 1f / 3f
        const val GAP_TOLERANCE = 1f
    }
}

package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.inktone.domain.model.FixedPageRegion
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val MAX_PAGE_SCALE = 8f
internal const val DOUBLE_TAP_SCALE = 2.5f

/** Au-dessous, la page est tenue pour non zoomée : les gestes reviennent au pager. */
internal const val ZOOMED_THRESHOLD = 1.01f

/** Part du viewport rendue au-delà de chaque bord visible, pour qu'un petit déplacement reste net. */
private const val DETAIL_MARGIN = 0.15f

/**
 * Zoom et déplacement d'une page à pagination fixe. [offset] est relatif au
 * centre du viewport : (0, 0) affiche la page centrée.
 */
internal data class FixedPageTransform(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    val isZoomed: Boolean get() = scale > ZOOMED_THRESHOLD
}

/** Taille de la page entière dans [viewport], sans déformation. */
internal fun fittedPageSize(pageAspect: Float, viewport: Size): Size {
    if (pageAspect <= 0f || viewport.width <= 0f || viewport.height <= 0f) return Size.Zero
    return if (viewport.width / viewport.height > pageAspect) {
        Size(viewport.height * pageAspect, viewport.height)
    } else {
        Size(viewport.width, viewport.width / pageAspect)
    }
}

/** Déplacement maximal de chaque côté : nul sur l'axe où la page tient dans le viewport. */
internal fun maxPageOffset(scale: Float, fitted: Size, viewport: Size): Offset = Offset(
    ((fitted.width * scale - viewport.width) / 2f).coerceAtLeast(0f),
    ((fitted.height * scale - viewport.height) / 2f).coerceAtLeast(0f),
)

internal fun FixedPageTransform.bounded(fitted: Size, viewport: Size): FixedPageTransform {
    val max = maxPageOffset(scale, fitted, viewport)
    return copy(offset = Offset(offset.x.coerceIn(-max.x, max.x), offset.y.coerceIn(-max.y, max.y)))
}

/**
 * Pincement : le point de la page sous [centroid] (coordonnées du viewport) y
 * reste, puis suit [pan].
 */
internal fun FixedPageTransform.zoomedBy(
    zoom: Float,
    centroid: Offset,
    pan: Offset,
    fitted: Size,
    viewport: Size,
): FixedPageTransform {
    val newScale = (scale * zoom).coerceIn(1f, MAX_PAGE_SCALE)
    val focus = centroid - Offset(viewport.width / 2f, viewport.height / 2f)
    val newOffset = focus - (focus - offset) * (newScale / scale) + pan
    return FixedPageTransform(newScale, newOffset).bounded(fitted, viewport)
}

/** Cible du double appui : page entière si elle est zoomée, sinon pleine largeur ou [DOUBLE_TAP_SCALE]. */
internal fun FixedPageTransform.doubleTapTarget(tap: Offset, fitted: Size, viewport: Size): FixedPageTransform {
    if (isZoomed || fitted.width <= 0f) return FixedPageTransform()
    val fillWidth = viewport.width / fitted.width
    val target = if (fillWidth > 1.2f) fillWidth else DOUBLE_TAP_SCALE
    return zoomedBy(target / scale, tap, Offset.Zero, fitted, viewport)
}

/** Vrai si un glissement horizontal [dragX] ne déplacerait plus la page : il revient au pager. */
internal fun FixedPageTransform.isAtEdgeFor(dragX: Float, fitted: Size, viewport: Size): Boolean {
    val max = maxPageOffset(scale, fitted, viewport).x
    return if (dragX > 0f) offset.x >= max - 0.5f else offset.x <= -max + 0.5f
}

/** Part de la page au-dessus du viewport, 0 en haut et 1 en bas. */
internal fun FixedPageTransform.verticalProgress(fitted: Size, viewport: Size): Float {
    val max = maxPageOffset(scale, fitted, viewport).y
    return if (max <= 0f) 0f else ((max - offset.y) / (2f * max)).coerceIn(0f, 1f)
}

/** Rectangle de la page entière dans le viewport, zoom et déplacement compris. */
internal fun FixedPageTransform.pageRect(fitted: Size, viewport: Size): Rect {
    val size = fitted * scale
    return Rect(
        Offset(
            viewport.width / 2f + offset.x - size.width / 2f,
            viewport.height / 2f + offset.y - size.height / 2f,
        ),
        size,
    )
}

/**
 * Région de la page visible à ce zoom, élargie de [margin] viewport. Sa taille ne
 * dépend que du viewport : la mémoire d'un rendu reste constante à tout zoom.
 */
internal fun FixedPageTransform.visibleRegion(
    fitted: Size,
    viewport: Size,
    margin: Float = DETAIL_MARGIN,
): FixedPageRegion? = visibleRegionOf(pageRect(fitted, viewport), viewport, margin)

/** Région d'une page placée en [page] dans le viewport qui s'y voit, élargie de [margin] viewport. */
internal fun visibleRegionOf(page: Rect, viewport: Size, margin: Float = DETAIL_MARGIN): FixedPageRegion? {
    val width = page.width.roundToInt()
    val height = page.height.roundToInt()
    if (width <= 0 || height <= 0) return null
    val left = floor(-page.left - viewport.width * margin).toInt().coerceIn(0, width)
    val top = floor(-page.top - viewport.height * margin).toInt().coerceIn(0, height)
    val right = ceil(-page.left + viewport.width * (1f + margin)).toInt().coerceIn(0, width)
    val bottom = ceil(-page.top + viewport.height * (1f + margin)).toInt().coerceIn(0, height)
    if (right <= left || bottom <= top) return null
    return FixedPageRegion(width, height, left, top, right - left, bottom - top)
}

/** Vrai si un rendu de cette région montre déjà tout [other], au même zoom. */
internal fun FixedPageRegion.covers(other: FixedPageRegion): Boolean =
    pageWidthPx == other.pageWidthPx && pageHeightPx == other.pageHeightPx &&
        left <= other.left && top <= other.top &&
        left + widthPx >= other.left + other.widthPx && top + heightPx >= other.top + other.heightPx

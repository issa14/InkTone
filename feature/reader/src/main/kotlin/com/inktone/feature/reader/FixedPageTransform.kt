package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.sqrt

internal const val MAX_PAGE_SCALE = 5f
internal const val DOUBLE_TAP_SCALE = 2.5f

/** Au-dessous, la page est tenue pour non zoomée : les gestes reviennent au pager. */
internal const val ZOOMED_THRESHOLD = 1.01f

/** Plafond d'un rendu HD, 48 Mo en ARGB : au-delà de 100 Mo, Android refuse de dessiner. */
private const val MAX_DETAIL_PIXELS = 12_000_000f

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

/** Largeur du rendu HD à [scale], plafonnée en pixels. */
internal fun detailRenderWidth(scale: Float, fitted: Size): Int {
    if (fitted.width <= 0f || fitted.height <= 0f) return 0
    val capped = sqrt(MAX_DETAIL_PIXELS * fitted.width / fitted.height)
    return minOf(fitted.width * scale, capped).toInt()
}

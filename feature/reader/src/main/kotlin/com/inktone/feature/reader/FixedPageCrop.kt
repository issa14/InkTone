package com.inktone.feature.reader

import com.inktone.domain.model.FixedPageRegion
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Partie gardée d'une page, en fractions de sa largeur et de sa hauteur. */
internal data class PageFrame(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left in 0f..1f && right in 0f..1f && top in 0f..1f && bottom in 0f..1f) { "cadre hors de la page" }
        require(right > left && bottom > top) { "cadre vide" }
    }

    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun union(other: PageFrame) = PageFrame(
        minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom),
    )

    companion object {
        val FULL = PageFrame(0f, 0f, 1f, 1f)
    }
}

/**
 * Région de la page entière qui correspond à [region], exprimée dans la page
 * réduite à ce cadre : c'est elle que l'on rend.
 */
internal fun PageFrame.toWholePage(region: FixedPageRegion): FixedPageRegion {
    if (this == PageFrame.FULL) return region
    val pageWidth = (region.pageWidthPx / width).roundToInt().coerceAtLeast(region.widthPx)
    val pageHeight = (region.pageHeightPx / height).roundToInt().coerceAtLeast(region.heightPx)
    return FixedPageRegion(
        pageWidthPx = pageWidth,
        pageHeightPx = pageHeight,
        left = ((left * pageWidth).roundToInt() + region.left).coerceIn(0, pageWidth - region.widthPx),
        top = ((top * pageHeight).roundToInt() + region.top).coerceIn(0, pageHeight - region.heightPx),
        widthPx = region.widthPx,
        heightPx = region.heightPx,
    )
}

/**
 * Cadre de l'encre d'une vignette RVBA ([width] × [height]), marge comprise ;
 * `null` pour une page blanche. Un bord noir de numérisation compte comme de
 * l'encre : ce côté n'est pas rogné, plutôt que de risquer d'entamer le texte.
 */
internal fun inkFrame(pixels: ByteBuffer, width: Int, height: Int): PageFrame? {
    var left = width
    var right = -1
    var top = height
    var bottom = -1
    for (y in 0 until height) {
        for (x in 0 until width) {
            val offset = (y * width + x) * 4
            val luminance = (pixels.get(offset).toInt() and 0xFF) * 299 +
                (pixels.get(offset + 1).toInt() and 0xFF) * 587 +
                (pixels.get(offset + 2).toInt() and 0xFF) * 114
            if (luminance < INK_LUMINANCE * 1000) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    if (right < 0) return null
    return PageFrame(
        (left.toFloat() / width - PADDING).coerceAtLeast(0f),
        (top.toFloat() / height - PADDING).coerceAtLeast(0f),
        ((right + 1f) / width + PADDING).coerceAtMost(1f),
        ((bottom + 1f) / height + PADDING).coerceAtMost(1f),
    )
}

/**
 * Cadre commun à des pages : chaque bord englobe l'encre de toutes, sauf de la
 * plus débordante dès [MIN_SAMPLES_FOR_OUTLIER] pages. Une planche pleine page ne
 * l'élargit donc pas pour tout le livre ; elle
 * l'élargit pour elle seule ([PageFrame.union]). `null` si trop peu de marge à
 * gagner pour que le rognage serve.
 */
internal fun commonFrame(frames: List<PageFrame>): PageFrame? {
    if (frames.isEmpty()) return null
    val cut = if (frames.size >= MIN_SAMPLES_FOR_OUTLIER) 1 else 0
    val frame = PageFrame(
        frames.map { it.left }.sorted()[cut],
        frames.map { it.top }.sorted()[cut],
        frames.map { it.right }.sortedDescending()[cut],
        frames.map { it.bottom }.sortedDescending()[cut],
    )
    return frame.takeIf { it.width * it.height < MAX_USEFUL_AREA }
}

/** Pages échantillonnées pour le cadre commun d'une parité : la couverture et sa suivante exclues. */
internal fun framePageSamples(pageCount: Int, parity: Int): List<Int> {
    val candidates = (FIRST_SAMPLED_PAGE until pageCount).filter { it % 2 == parity }
    if (candidates.size <= MAX_SAMPLES) return candidates
    return List(MAX_SAMPLES) { candidates[it * (candidates.size - 1) / (MAX_SAMPLES - 1)] }
}

private const val INK_LUMINANCE = 225
private const val PADDING = 0.02f
private const val MIN_SAMPLES_FOR_OUTLIER = 5
private const val MAX_USEFUL_AREA = 0.95f
private const val FIRST_SAMPLED_PAGE = 2
// Une vignette coûte 14 à 53 ms (PDF réels, Snapdragon 680) : six par parité, plus
// la page affichée, retardent la première page de 0,2 à 0,7 s.
private const val MAX_SAMPLES = 6

/**
 * Lien sous [tap] sur une page affichée en [pageRect], réduite à [frame] ; une
 * marge de [slopPx] autour de chaque lien rattrape un doigt un peu à côté. Le plus
 * petit lien gagne quand deux se chevauchent.
 */
internal fun linkAt(
    links: List<com.inktone.domain.model.FixedPageLink>,
    frame: PageFrame,
    pageRect: androidx.compose.ui.geometry.Rect,
    tap: androidx.compose.ui.geometry.Offset,
    slopPx: Float,
): com.inktone.domain.model.FixedPageLink? {
    if (links.isEmpty() || pageRect.width <= 0f || pageRect.height <= 0f) return null
    val x = frame.left + (tap.x - pageRect.left) / pageRect.width * frame.width
    val y = frame.top + (tap.y - pageRect.top) / pageRect.height * frame.height
    val slopX = slopPx / pageRect.width * frame.width
    val slopY = slopPx / pageRect.height * frame.height
    return links.filter { it.contains(x, y, slopX, slopY) }.minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
}

/** Point de la page entière, en fractions, sous [point] d'une page affichée en [pageRect] et réduite à ce cadre. */
internal fun PageFrame.pagePoint(pageRect: androidx.compose.ui.geometry.Rect, point: androidx.compose.ui.geometry.Offset): androidx.compose.ui.geometry.Offset =
    androidx.compose.ui.geometry.Offset(
        left + (point.x - pageRect.left) / pageRect.width * width,
        top + (point.y - pageRect.top) / pageRect.height * height,
    )

/** Rectangle affiché d'une zone de la page entière ([area], en fractions), la page étant affichée en [pageRect]. */
internal fun PageFrame.place(area: com.inktone.domain.model.PageArea, pageRect: androidx.compose.ui.geometry.Rect): androidx.compose.ui.geometry.Rect =
    androidx.compose.ui.geometry.Rect(
        pageRect.left + (area.left - left) / width * pageRect.width,
        pageRect.top + (area.top - top) / height * pageRect.height,
        pageRect.left + (area.right - left) / width * pageRect.width,
        pageRect.top + (area.bottom - top) / height * pageRect.height,
    )

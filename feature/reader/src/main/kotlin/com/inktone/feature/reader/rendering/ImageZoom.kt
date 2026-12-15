package com.inktone.feature.reader.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/**
 * Zoom de la visionneuse d'image : échelle et décalage de l'image ajustée à l'écran, appliqués
 * autour du centre. Le décalage est toujours borné pour qu'aucun bord de l'image ne se décolle
 * du bord de l'écran tant qu'elle le dépasse.
 */
internal data class ImageZoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {

    val isZoomed: Boolean get() = scale > 1f

    /** Pincement ou glissement : le point sous [centroid] reste sous les doigts. */
    fun transformed(zoom: Float, centroid: Offset, pan: Offset, viewport: Size, content: Size): ImageZoom {
        val newScale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        val effective = newScale / scale
        val fromCenter = centroid - viewport.center()
        val newOffset = fromCenter * (1f - effective) + offset * effective + pan
        return ImageZoom(newScale, newOffset).clamped(viewport, content)
    }

    /** Double appui : zoom vers le point touché, ou retour à l'image entière. */
    fun toggled(tap: Offset, viewport: Size, content: Size): ImageZoom {
        if (isZoomed) return ImageZoom()
        val fromCenter = tap - viewport.center()
        return ImageZoom(DOUBLE_TAP_SCALE, fromCenter * (1f - DOUBLE_TAP_SCALE)).clamped(viewport, content)
    }

    private fun clamped(viewport: Size, content: Size): ImageZoom {
        val fitted = fittedSize(viewport, content)
        val maxX = ((fitted.width * scale - viewport.width) / 2f).coerceAtLeast(0f)
        val maxY = ((fitted.height * scale - viewport.height) / 2f).coerceAtLeast(0f)
        // `+ 0f` ramène -0 à 0 : deux zooms identiques restent égaux.
        return copy(offset = Offset(offset.x.coerceIn(-maxX, maxX) + 0f, offset.y.coerceIn(-maxY, maxY) + 0f))
    }

    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 8f
        const val DOUBLE_TAP_SCALE = 2.5f
    }
}

/** Taille de [content] ajustée dans [viewport] sans rognage ; le viewport entier si [content] est inconnue. */
internal fun fittedSize(viewport: Size, content: Size): Size {
    if (content.isUnspecifiedOrEmpty()) return viewport
    val factor = minOf(viewport.width / content.width, viewport.height / content.height)
    return Size(content.width * factor, content.height * factor)
}

private fun Size.isUnspecifiedOrEmpty(): Boolean = this == Size.Unspecified || width <= 0f || height <= 0f

private fun Size.center(): Offset = Offset(width / 2f, height / 2f)

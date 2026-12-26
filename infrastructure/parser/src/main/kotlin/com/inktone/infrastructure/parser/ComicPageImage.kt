package com.inktone.infrastructure.parser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import kotlin.math.ceil
import kotlin.math.floor

/** Rectangle de l'image à décoder pour une région, et pas d'échantillonnage du décodeur. */
internal data class ComicDecodePlan(val left: Int, val top: Int, val right: Int, val bottom: Int, val sampleSize: Int)

/**
 * Partie d'une image de [imageWidth] × [imageHeight] que montre [region], élargie au pixel entier.
 * Le pas est la plus grande puissance de deux qui garde au moins un pixel décodé par pixel affiché.
 */
internal fun comicDecodePlan(region: FixedPageRegion, imageWidth: Int, imageHeight: Int): ComicDecodePlan {
    val scaleX = imageWidth.toFloat() / region.pageWidthPx
    val scaleY = imageHeight.toFloat() / region.pageHeightPx
    val left = floor(region.left * scaleX).toInt().coerceIn(0, imageWidth - 1)
    val top = floor(region.top * scaleY).toInt().coerceIn(0, imageHeight - 1)
    val right = ceil((region.left + region.widthPx) * scaleX).toInt().coerceIn(left + 1, imageWidth)
    val bottom = ceil((region.top + region.heightPx) * scaleY).toInt().coerceIn(top + 1, imageHeight)
    var sample = 1
    while (minOf(scaleX, scaleY) >= sample * 2) sample *= 2
    return ComicDecodePlan(left, top, right, bottom, sample)
}

/** Image d'une page, décodée par régions : une planche en haute définition ne tient pas toujours entière en mémoire. */
internal class ComicPageImage private constructor(
    private val bytes: ByteArray,
    val size: FixedPageSize,
) {
    // `null` pour un format que le décodeur par région ignore (GIF, BMP) : l'image se décode alors entière.
    @Suppress("DEPRECATION") // La surcharge sans `isShareable` n'existe que depuis Android 12.
    private val decoder: BitmapRegionDecoder? by lazy {
        runCatching { BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false) }.getOrNull()
    }
    private var isDecoderUsed = false

    /** Peint [region] sur [target], de mêmes dimensions ; `false` si l'image ne se décode pas. */
    fun drawRegion(region: FixedPageRegion, target: Bitmap): Boolean {
        val plan = comicDecodePlan(region, size.widthPt, size.heightPt)
        val options = BitmapFactory.Options().apply {
            inSampleSize = plan.sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        isDecoderUsed = true
        val covered = Rect(plan.left, plan.top, plan.right, plan.bottom)
        val fromRegion = decoder?.let { runCatching { it.decodeRegion(covered, options) }.getOrNull() }
        val decoded = fromRegion ?: BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
        if (fromRegion == null) covered.set(0, 0, size.widthPt, size.heightPt)
        val scaleX = region.pageWidthPx.toFloat() / size.widthPt
        val scaleY = region.pageHeightPx.toFloat() / size.heightPt
        val destination = RectF(
            covered.left * scaleX - region.left,
            covered.top * scaleY - region.top,
            covered.right * scaleX - region.left,
            covered.bottom * scaleY - region.top,
        )
        val canvas = Canvas(target)
        // Une image transparente se lit sur du papier, pas sur le contenu précédent du bitmap réemployé.
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(decoded, null, destination, Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        decoded.recycle()
        return true
    }

    fun recycle() {
        if (isDecoderUsed) decoder?.recycle()
    }

    companion object {
        /** `null` si [bytes] n'est pas une image lisible. */
        fun of(bytes: ByteArray): ComicPageImage? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            return ComicPageImage(bytes, FixedPageSize(bounds.outWidth, bounds.outHeight))
        }
    }
}

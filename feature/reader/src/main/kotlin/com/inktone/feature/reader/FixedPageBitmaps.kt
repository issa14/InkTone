package com.inktone.feature.reader

import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.geometry.Size
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Bitmaps des pages d'un document, partagés par toutes les pages du pager : les
 * pages entières voisines en cache, un seul tampon de transfert pour tous les
 * rendus.
 */
internal class FixedPageBitmaps(
    private val pageSize: suspend (pageIndex: Int) -> FixedPageSize?,
    private val renderRegion: suspend (pageIndex: Int, region: FixedPageRegion, target: ByteBuffer) -> Boolean,
) {
    private val rendering = Mutex()
    private var transfer: ByteBuffer? = null

    // Dernier bitmap évincé, réemployé s'il a la bonne taille : pas d'allocation
    // de plusieurs Mo à chaque page tournée.
    private var spare: Bitmap? = null

    private val pages = object : LruCache<Int, Bitmap>(MAX_PAGES) {
        override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
            if (evicted) spare = oldValue
        }
    }

    private val sizes = mutableMapOf<Int, FixedPageSize>()

    /** Viewport du dernier rendu, celui de toutes les pages du pager. */
    var viewport: Size = Size.Zero
        private set

    suspend fun size(pageIndex: Int): FixedPageSize? =
        sizes[pageIndex] ?: guarded(pageIndex) { pageSize(pageIndex) }?.also { sizes[pageIndex] = it }

    /** Ratio de la page, ou celui d'une page déjà vue : un livre n'a le plus souvent qu'un format. */
    fun presumedAspect(pageIndex: Int): Float =
        (sizes[pageIndex] ?: sizes.values.lastOrNull())?.aspect ?: A4_ASPECT

    /** Page déjà rendue, pour l'afficher dès la première image ; `null` sinon. */
    fun cached(pageIndex: Int): Bitmap? = pages.get(pageIndex)

    /** Page entière ajustée à [viewport], du cache ou rendue ; `null` si elle est illisible. */
    suspend fun page(pageIndex: Int, size: FixedPageSize, viewport: Size): Bitmap? {
        val fitted = fittedPageSize(size.aspect, viewport)
        val width = fitted.width.roundToInt()
        val height = fitted.height.roundToInt()
        if (width <= 0 || height <= 0) return null
        this.viewport = viewport
        return rendering.withLock {
            pages.get(pageIndex)?.takeIf { it.width == width && it.height == height }
                ?: render(pageIndex, FixedPageRegion.wholePage(width, height))?.also { pages.put(pageIndex, it) }
        }
    }

    /** Rendu ponctuel d'une région, hors cache : ses dimensions suivent le zoom. */
    suspend fun detail(pageIndex: Int, region: FixedPageRegion): Bitmap? =
        rendering.withLock { render(pageIndex, region) }

    private suspend fun render(pageIndex: Int, region: FixedPageRegion): Bitmap? = guarded(pageIndex) {
        val buffer = transfer?.takeIf { it.capacity() >= region.byteCount }
            ?: ByteBuffer.allocateDirect(region.byteCount).also { transfer = it }
        buffer.clear()
        if (!renderRegion(pageIndex, region, buffer)) return@guarded null
        withContext(Dispatchers.Default) {
            val reusable = spare?.takeIf { it.width == region.widthPx && it.height == region.heightPx }
            if (reusable != null) spare = null
            val bitmap = reusable ?: Bitmap.createBitmap(region.widthPx, region.heightPx, Bitmap.Config.ARGB_8888)
            buffer.rewind()
            bitmap.copyPixelsFromBuffer(buffer)
            bitmap
        }
    }

    /** Page corrompue ou mémoire insuffisante : un repli par page, jamais un écran qui tombe. */
    private suspend fun <T> guarded(pageIndex: Int, block: suspend () -> T?): T? = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        Log.e(TAG, "Echec du rendu PDF de la page $pageIndex", throwable)
        null
    }

    private companion object {
        const val TAG = "FixedPageBitmaps"
        const val A4_ASPECT = 210f / 297f

        /** Page active et trois de chaque côté : le pré-rendu des voisines n'évince rien d'utile. */
        const val MAX_PAGES = 7
    }
}

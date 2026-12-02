package com.inktone.feature.reader

import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.geometry.Size
import com.inktone.domain.model.FixedPageLink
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
 * rendus. Avec [cropsMargins], chaque page est réduite à son [PageFrame] : les
 * régions demandées le sont dans la page réduite.
 */
internal class FixedPageBitmaps(
    private val pageCount: Int,
    private val cropsMargins: Boolean,
    private val pageSize: suspend (pageIndex: Int) -> FixedPageSize?,
    private val renderRegion: suspend (pageIndex: Int, region: FixedPageRegion, target: ByteBuffer) -> Boolean,
    private val pageLinks: suspend (pageIndex: Int) -> List<FixedPageLink> = { emptyList() },
) {
    private val links = mutableMapOf<Int, List<FixedPageLink>>()

    suspend fun links(pageIndex: Int): List<FixedPageLink> =
        links[pageIndex] ?: (guarded(pageIndex) { pageLinks(pageIndex) } ?: emptyList()).also { links[pageIndex] = it }

    /** Cadre déjà calculé de la page, la page entière sinon. */
    fun frameOf(pageIndex: Int): PageFrame = frames[pageIndex] ?: PageFrame.FULL

    private val rendering = Mutex()

    // La page et ses voisines pré-rendues demandent leur cadre en même temps : un seul calcul.
    private val framing = Mutex()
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
    private val frames = mutableMapOf<Int, PageFrame>()
    private val inkFrames = mutableMapOf<Int, PageFrame?>()
    private val commonFrames = mutableMapOf<Int, PageFrame?>()
    private var lastAspect: Float? = null

    /** Viewport du dernier rendu, celui de toutes les pages du pager. */
    var viewport: Size = Size.Zero
        private set

    suspend fun size(pageIndex: Int): FixedPageSize? =
        sizes[pageIndex] ?: guarded(pageIndex) { pageSize(pageIndex) }?.also { sizes[pageIndex] = it }

    /** Ratio affiché de la page, ou celui d'une page déjà vue : un livre n'a le plus souvent qu'un format. */
    fun presumedAspect(pageIndex: Int): Float =
        sizes[pageIndex]?.let { size -> frames[pageIndex]?.let { aspectOf(size, it) } } ?: lastAspect ?: A4_ASPECT

    /** Ratio de la page telle qu'affichée, rognée ou non. */
    suspend fun displayAspect(pageIndex: Int, size: FixedPageSize): Float =
        aspectOf(size, frame(pageIndex, size)).also { lastAspect = it }

    private fun aspectOf(size: FixedPageSize, frame: PageFrame) = size.aspect * frame.width / frame.height

    /**
     * Cadre gardé de la page : celui des pages de même parité, pour que le texte
     * reste en place d'une page à l'autre, élargi si l'encre de celle-ci en déborde.
     */
    private suspend fun frame(pageIndex: Int, size: FixedPageSize): PageFrame {
        if (!cropsMargins) return PageFrame.FULL
        return framing.withLock { frames[pageIndex] ?: computeFrame(pageIndex, size) }
    }

    private suspend fun computeFrame(pageIndex: Int, size: FixedPageSize): PageFrame {
        val parity = pageIndex % 2
        if (parity !in commonFrames) {
            commonFrames[parity] = commonFrame(framePageSamples(pageCount, parity).mapNotNull { inkFrame(it) })
        }
        val common = commonFrames[parity]
        val own = inkFrame(pageIndex, size)
        val frame = when {
            common == null -> own ?: PageFrame.FULL
            own == null -> common
            else -> common.union(own)
        }
        return frame.also { frames[pageIndex] = it }
    }

    private suspend fun inkFrame(pageIndex: Int, size: FixedPageSize? = null): PageFrame? {
        if (pageIndex in inkFrames) return inkFrames[pageIndex]
        val pageSize = size ?: size(pageIndex) ?: return null
        val region = FixedPageRegion.wholePage(INK_SAMPLE_WIDTH, (INK_SAMPLE_WIDTH / pageSize.aspect).roundToInt().coerceAtLeast(1))
        val frame = rendering.withLock {
            guarded(pageIndex) {
                val buffer = transferBuffer(region.byteCount)
                if (renderRegion(pageIndex, region, buffer)) inkFrame(buffer, region.widthPx, region.heightPx) else null
            }
        }
        return frame.also { inkFrames[pageIndex] = it }
    }

    /** Page déjà rendue, pour l'afficher dès la première image ; `null` sinon. */
    fun cached(pageIndex: Int): Bitmap? = pages.get(pageIndex)

    /** Page entière ajustée à [viewport], du cache ou rendue ; `null` si elle est illisible. */
    suspend fun page(pageIndex: Int, size: FixedPageSize, viewport: Size): Bitmap? {
        val fitted = fittedPageSize(displayAspect(pageIndex, size), viewport)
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
        val buffer = transferBuffer(region.byteCount)
        val frame = frames[pageIndex] ?: PageFrame.FULL
        if (!renderRegion(pageIndex, frame.toWholePage(region), buffer)) return@guarded null
        withContext(Dispatchers.Default) {
            val reusable = spare?.takeIf { it.width == region.widthPx && it.height == region.heightPx }
            if (reusable != null) spare = null
            val bitmap = reusable ?: Bitmap.createBitmap(region.widthPx, region.heightPx, Bitmap.Config.ARGB_8888)
            buffer.rewind()
            bitmap.copyPixelsFromBuffer(buffer)
            bitmap
        }
    }

    private fun transferBuffer(byteCount: Int): ByteBuffer =
        (transfer?.takeIf { it.capacity() >= byteCount } ?: ByteBuffer.allocateDirect(byteCount).also { transfer = it })
            .apply { clear() }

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

        /** Largeur des vignettes où l'on cherche l'encre : un pixel vaut moins d'un millimètre de page. */
        const val INK_SAMPLE_WIDTH = 160

        /** Page active et trois de chaque côté : le pré-rendu des voisines n'évince rien d'utile. */
        const val MAX_PAGES = 7
    }
}

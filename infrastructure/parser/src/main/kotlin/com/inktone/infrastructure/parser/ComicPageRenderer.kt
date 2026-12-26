package com.inktone.infrastructure.parser

import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import com.inktone.domain.model.FixedPageLink
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import com.inktone.domain.model.PageArea
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.FixedPageDocument
import com.inktone.domain.service.FixedPageOpenResult
import com.inktone.domain.service.FixedPageRenderer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/** Rend les pages d'une BD (CBZ) ; l'archive reste ouverte pour toute la session de lecture. */
@Singleton
class ComicPageRenderer @Inject constructor(
    private val fileStorageService: FileStorageService,
) : FixedPageRenderer {

    override suspend fun open(fileUri: String): FixedPageOpenResult = withContext(Dispatchers.IO) {
        when (val result = fileStorageService.openComic(fileUri)) {
            is ComicOpenResult.Success -> {
                if (result.archive.pageNames.isEmpty()) {
                    result.archive.close()
                    FixedPageOpenResult.Failed("Archive sans image : $fileUri")
                } else {
                    FixedPageOpenResult.Success(ComicDocument(result.archive))
                }
            }
            ComicOpenResult.NotZip, ComicOpenResult.Unreadable -> FixedPageOpenResult.Failed("Archive illisible : $fileUri")
        }
    }
}

private class ComicDocument(private val archive: ComicArchive) : FixedPageDocument {

    override val pageCount: Int = archive.pageNames.size

    // L'état ci-dessous n'est touché que depuis ce dispatcher à un seul fil : la fermeture passe après les rendus.
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var isClosed = false
    private val sizes = mutableMapOf<Int, FixedPageSize>()
    private var scratch: Bitmap? = null
    private val images = object : LruCache<Int, ComicPageImage>(IMAGES_KEPT) {
        override fun entryRemoved(evicted: Boolean, key: Int, oldValue: ComicPageImage, newValue: ComicPageImage?) = oldValue.recycle()
    }

    override suspend fun pageSize(pageIndex: Int): FixedPageSize? = onPage(pageIndex) {
        sizes[pageIndex] ?: image(pageIndex)?.size?.also { sizes[pageIndex] = it }
    }

    override suspend fun render(pageIndex: Int, region: FixedPageRegion, target: ByteBuffer): Boolean = onPage(pageIndex) {
        val bitmap = scratchBitmap(region.widthPx, region.heightPx)
        if (image(pageIndex)?.drawRegion(region, bitmap) != true) return@onPage false
        target.clear()
        bitmap.copyPixelsToBuffer(target)
        target.rewind()
        true
    } ?: false

    // Une planche est une image : ni lien, ni texte.
    override suspend fun links(pageIndex: Int): List<FixedPageLink> = emptyList()
    override suspend fun textOffsetAt(pageIndex: Int, x: Float, y: Float): Int? = null
    override suspend fun textAreas(pageIndex: Int, start: Int, endExclusive: Int): List<PageArea> = emptyList()

    private fun image(pageIndex: Int): ComicPageImage? =
        images.get(pageIndex) ?: archive.pageBytes(pageIndex)?.let { ComicPageImage.of(it) }?.also { images.put(pageIndex, it) }

    private fun scratchBitmap(width: Int, height: Int): Bitmap {
        scratch?.let { if (it.width == width && it.height == height) return it }
        scratch?.recycle()
        scratch = null
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { scratch = it }
    }

    /** `null` hors bornes, archive fermée ou page illisible : un échec ponctuel ne coûte pas la session de lecture. */
    private suspend fun <T> onPage(pageIndex: Int, block: () -> T): T? = withContext(dispatcher) {
        if (isClosed || pageIndex !in 0 until pageCount) return@withContext null
        try {
            block()
        } catch (e: Exception) {
            Log.w("ComicPageRenderer", "echec sur la page $pageIndex", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w("ComicPageRenderer", "memoire insuffisante pour la page $pageIndex", e)
            null
        }
    }

    override fun close() {
        CoroutineScope(dispatcher).launch {
            if (isClosed) return@launch
            isClosed = true
            images.evictAll()
            scratch?.recycle()
            scratch = null
            archive.close()
        }
    }

    private companion object {
        /** Page affichée et ses voisines pré-rendues, encore compressées. */
        const val IMAGES_KEPT = 3
    }
}

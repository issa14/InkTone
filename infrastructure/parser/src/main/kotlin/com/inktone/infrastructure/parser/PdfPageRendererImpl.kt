package com.inktone.infrastructure.parser

import android.graphics.Bitmap
import com.inktone.domain.model.FixedPageLink
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import com.inktone.domain.model.PageArea
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.FixedPageDocument
import com.inktone.domain.service.FixedPageOpenResult
import com.inktone.domain.service.FixedPageRenderer
import io.legere.pdfiumandroid.PdfDocument
import io.legere.pdfiumandroid.PdfPage
import io.legere.pdfiumandroid.PdfiumCore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémente [FixedPageRenderer] via PDFium (Lot 12, tâche 12.7) — même
 * binding que [PdfPublicationParser], mais cycle de vie distinct
 * (décision actée 14 du plan) : [PdfPublicationParser.parse] ouvre,
 * extrait, ferme en un aller-retour ; le [FixedPageDocument] produit ici
 * reste ouvert pour toute la session de lecture, fermé explicitement par
 * l'appelant.
 */
@Singleton
class PdfPageRendererImpl @Inject constructor(
    private val fileStorageService: FileStorageService,
) : FixedPageRenderer {

    // Contexte natif PDFium non thread-safe (verifie tache 12.1) — meme
    // discipline que PdfPublicationParser : dispatcher a un seul thread
    // dedie a ce renderer, distinct de celui du parser (les deux ouvrent
    // des documents PDFium independants, jamais partages).
    private val pdfiumDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val pdfiumCore = PdfiumCore()

    override suspend fun open(fileUri: String): FixedPageOpenResult = withContext(pdfiumDispatcher) {
        val pdf = when (val result = pdfiumCore.openPdf(fileStorageService, fileUri)) {
            is PdfOpenResult.Success -> result.pdf
            PdfOpenResult.PasswordProtected ->
                return@withContext FixedPageOpenResult.Failed("PDF protege par mot de passe : $fileUri")
            is PdfOpenResult.Corrupted ->
                return@withContext FixedPageOpenResult.Failed("PDF illisible ou corrompu : ${result.message}")
            PdfOpenResult.TooLarge -> return@withContext FixedPageOpenResult.Failed("PDF trop volumineux : $fileUri")
            PdfOpenResult.NotPdf, PdfOpenResult.Unreadable ->
                return@withContext FixedPageOpenResult.Failed("Fichier introuvable ou illisible : $fileUri")
        }

        val pageCount = pdf.document.getPageCount()
        if (pageCount <= 0) {
            pdf.close()
            return@withContext FixedPageOpenResult.Failed("PDF sans page exploitable : $fileUri")
        }

        FixedPageOpenResult.Success(PdfFixedPageDocument(pdf, pageCount, pdfiumDispatcher))
    }
}

private class PdfFixedPageDocument(
    private val pdf: OpenPdf,
    override val pageCount: Int,
    private val pdfiumDispatcher: CoroutineDispatcher,
) : FixedPageDocument {

    private var isClosed = false // accédé depuis [pdfiumDispatcher] seulement

    // Accédés depuis [pdfiumDispatcher] seulement, comme [isClosed].
    private val sizes = mutableMapOf<Int, FixedPageSize>()
    private var scratch: Bitmap? = null

    override suspend fun pageSize(pageIndex: Int): FixedPageSize? = withContext(pdfiumDispatcher) { sizes[pageIndex] }
        ?: onPage(pageIndex) { page ->
            FixedPageSize(page.getPageWidthPoint(), page.getPageHeightPoint()).also { sizes[pageIndex] = it }
        }

    override suspend fun render(pageIndex: Int, region: FixedPageRegion, target: ByteBuffer): Boolean =
        onPage(pageIndex) { page ->
            val bitmap = scratchBitmap(region.widthPx, region.heightPx)
            // La page entière est placée de sorte que la région tombe sur le bitmap ; PDFium ne peint que lui.
            page.renderPageBitmap(
                bitmap, -region.left, -region.top, region.pageWidthPx, region.pageHeightPx,
                renderAnnot = true, textMask = false,
            )
            target.clear()
            bitmap.copyPixelsToBuffer(target)
            target.rewind()
            true
        } ?: false

    override suspend fun links(pageIndex: Int): List<FixedPageLink> = onPage(pageIndex) { page ->
        val width = page.getPageWidthPoint().toFloat()
        val height = page.getPageHeightPoint().toFloat()
        if (width <= 0f || height <= 0f) return@onPage emptyList()
        page.getPageLinks().mapNotNull { link -> link.toFixedPageLink(width, height, pageCount) }
    } ?: emptyList()

    /** Correspondance texte de la page ↔ caractères PDFium, gardée pour les quelques pages lues. */
    private val textMaps = android.util.LruCache<Int, PdfPageTextMap>(TEXT_MAPS_KEPT)

    private fun PdfPage.textMap(pageIndex: Int): PdfPageTextMap =
        textMaps.get(pageIndex) ?: openTextPage().use { textPage ->
            PdfPageTextMap(pdfTextRawIndices(layOutPdfTextMapped(textPage.readLines())), textPage.textPageCountChars())
        }.also { textMaps.put(pageIndex, it) }

    override suspend fun textOffsetAt(pageIndex: Int, x: Float, y: Float): Int? = onPage(pageIndex) { page ->
        val width = page.getPageWidthPoint().toDouble()
        val height = page.getPageHeightPoint().toDouble()
        val raw = page.openTextPage().use { textPage ->
            textPage.textPageGetCharIndexAtPos(x * width, (1 - y) * height, HIT_TOLERANCE_PT, HIT_TOLERANCE_PT)
        }
        page.textMap(pageIndex).offsetOf(raw)
    }

    override suspend fun textAreas(pageIndex: Int, start: Int, endExclusive: Int): List<PageArea> = onPage(pageIndex) { page ->
        val width = page.getPageWidthPoint().toFloat()
        val height = page.getPageHeightPoint().toFloat()
        val runs = page.textMap(pageIndex).rawRuns(start, endExclusive)
        page.openTextPage().use { textPage ->
            runs.flatMap { run ->
                (0 until textPage.textPageCountRects(run.first, run.last - run.first + 1)).mapNotNull { index ->
                    textPage.textPageGetRect(index)?.let { rect ->
                        PageArea(
                            left = (minOf(rect.left, rect.right) / width).coerceIn(0f, 1f),
                            top = (1f - maxOf(rect.top, rect.bottom) / height).coerceIn(0f, 1f),
                            right = (maxOf(rect.left, rect.right) / width).coerceIn(0f, 1f),
                            bottom = (1f - minOf(rect.top, rect.bottom) / height).coerceIn(0f, 1f),
                        )
                    }
                }
            }
        }
    } ?: emptyList()

    /** PDFium ne sait écrire que dans un bitmap : un seul, réutilisé tant que la taille ne change pas. */
    private fun scratchBitmap(width: Int, height: Int): Bitmap {
        scratch?.let { if (it.width == width && it.height == height) return it }
        scratch?.recycle()
        scratch = null
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { scratch = it }
    }

    /** `null` hors bornes, document fermé ou échec natif : un échec ponctuel ne coûte pas la session de lecture. */
    private suspend fun <T> onPage(pageIndex: Int, block: (PdfPage) -> T): T? = withContext(pdfiumDispatcher) {
        if (isClosed || pageIndex !in 0 until pageCount) return@withContext null
        try {
            pdf.document.openPage(pageIndex).use(block)
        } catch (e: Exception) {
            android.util.Log.w("PdfPageRenderer", "echec sur la page $pageIndex", e)
            null
        } catch (e: OutOfMemoryError) {
            android.util.Log.w("PdfPageRenderer", "memoire insuffisante pour la page $pageIndex", e)
            null
        }
    }

    /** Derrière les rendus en cours : le natif ne survit pas à une page d'un document fermé. */
    override fun close() {
        CoroutineScope(pdfiumDispatcher).launch {
            if (isClosed) return@launch
            isClosed = true
            scratch?.recycle()
            scratch = null
            runCatching { pdf.close() }
        }
    }
}

/**
 * Rectangle PDFium en points, origine en bas à gauche (haut > bas), ramené en
 * fractions de la page. Seules les adresses web et de courriel sont gardées : un
 * PDF ne doit pas pouvoir faire ouvrir n'importe quel schéma d'URI.
 */
internal fun PdfDocument.Link.toFixedPageLink(width: Float, height: Float, pageCount: Int): FixedPageLink? {
    val rect = bounds
    val left = (minOf(rect.left, rect.right) / width).coerceIn(0f, 1f)
    val right = (maxOf(rect.left, rect.right) / width).coerceIn(0f, 1f)
    val top = (1f - maxOf(rect.top, rect.bottom) / height).coerceIn(0f, 1f)
    val bottom = (1f - minOf(rect.top, rect.bottom) / height).coerceIn(0f, 1f)
    if (left >= right || top >= bottom) return null
    val target = destPageIdx?.takeIf { it in 0 until pageCount }
    val address = uri?.trim()?.takeIf { target == null && SAFE_LINK_SCHEMES.any { scheme -> it.startsWith(scheme, ignoreCase = true) } }
    if (target == null && address == null) return null
    return FixedPageLink(left, top, right, bottom, targetPage = target, uri = address)
}

private val SAFE_LINK_SCHEMES = listOf("http://", "https://", "mailto:")

private const val TEXT_MAPS_KEPT = 8

/** Distance, en points, à laquelle un appui trouve encore le caractère le plus proche. */
private const val HIT_TOLERANCE_PT = 12.0

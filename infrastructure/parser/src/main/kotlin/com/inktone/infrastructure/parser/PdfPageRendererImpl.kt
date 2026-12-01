package com.inktone.infrastructure.parser

import com.inktone.domain.model.RenderedPage
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.FixedPageDocument
import com.inktone.domain.service.FixedPageOpenResult
import com.inktone.domain.service.FixedPageRenderer
import io.legere.pdfiumandroid.PdfiumCore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    override suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): RenderedPage? = withContext(pdfiumDispatcher) {
        if (isClosed || pageIndex !in 0 until pageCount) return@withContext null
        try {
            pdf.document.openPage(pageIndex).use { page ->
                val bitmap = page.renderToBitmap(targetWidthPx) ?: return@use null
                try {
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    RenderedPage(widthPx = bitmap.width, heightPx = bitmap.height, pixelsArgb = pixels)
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (e: Exception) {
            // Meme discipline safeNativeCall : un echec de rendu ponctuel
            // (page corrompue isolement, erreur native transitoire) ne
            // doit jamais crasher la session de lecture en cours. Mais il
            // ne doit pas disparaitre sans laisser de trace.
            android.util.Log.w("PdfPageRenderer", "echec de rendu de la page $pageIndex", e)
            null
        }
    }

    /** Derrière les rendus en cours : le natif ne survit pas à une page d'un document fermé. */
    override fun close() {
        CoroutineScope(pdfiumDispatcher).launch {
            if (isClosed) return@launch
            isClosed = true
            runCatching { pdf.close() }
        }
    }
}

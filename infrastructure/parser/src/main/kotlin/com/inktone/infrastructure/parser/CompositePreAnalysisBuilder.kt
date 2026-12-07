package com.inktone.infrastructure.parser

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.Chapter
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.PreAnalysisBuilder
import io.legere.pdfiumandroid.PdfiumCore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Analyse hors session de lecture, aiguillée comme [CompositeChapterParser] par la forme du href. */
@Singleton
class CompositePreAnalysisBuilder @Inject constructor(
    // Même instance singleton que celle de CompositeChapterParser :
    // [onPreAnalysisRewritten] doit vider LA mémoïsation que lit le Lecteur.
    private val epubChapterParser: EpubChapterParser,
    private val fileStorageService: FileStorageService,
) : PreAnalysisBuilder {

    private val pdfiumCore = PdfiumCore()

    // Distinct de celui du parseur : analyser un livre de 1 000 pages ne doit pas
    // faire attendre l'ouverture d'un autre. Les appels natifs, eux, se
    // sérialisent page par page dans la bibliothèque.
    private val analysisDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    override suspend fun analyzeAll(fileUri: String, chapterHrefs: List<String>, language: ContentLanguage): List<Chapter> {
        val pages = chapterHrefs.map { pageIndexOf(it) }
        if (pages.isEmpty() || pages.any { it == null }) return epubChapterParser.analyzeAll(fileUri, chapterHrefs, language)
        return analyzePdf(fileUri, pages.filterNotNull(), language)
    }

    private suspend fun analyzePdf(fileUri: String, pages: List<Int>, language: ContentLanguage): List<Chapter> = withContext(analysisDispatcher) {
        val pdf = (pdfiumCore.openPdf(fileStorageService, fileUri) as? PdfOpenResult.Success)?.pdf
            ?: throw IOException("PDF illisible : $fileUri")
        try {
            pages.map { pageIndex ->
                ensureActive()
                pdf.document.openPage(pageIndex).use { page -> page.toChapter(pageIndex, language) }
            }
        } finally {
            pdf.close()
        }
    }

    override fun onPreAnalysisRewritten(publicationId: String) =
        epubChapterParser.onPreAnalysisRewritten(publicationId)
}

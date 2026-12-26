package com.inktone.infrastructure.parser

import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.FixedPageOpenResult
import com.inktone.domain.service.FixedPageRenderer
import javax.inject.Inject
import javax.inject.Singleton

/** Aiguille le rendu des pages fixes par extension, comme [CompositePublicationParser] le parsing. */
@Singleton
class CompositeFixedPageRenderer @Inject constructor(
    private val pdfRenderer: PdfPageRendererImpl,
    private val comicRenderer: ComicPageRenderer,
    private val fileStorageService: FileStorageService,
) : FixedPageRenderer {

    override suspend fun open(fileUri: String): FixedPageOpenResult {
        val fileName = fileStorageService.getFileName(fileUri) ?: fileUri
        return if (fileName.endsWith(".cbz", ignoreCase = true)) comicRenderer.open(fileUri) else pdfRenderer.open(fileUri)
    }
}

package com.inktone.domain.usecase

import com.inktone.domain.service.OpdsDownloadScheduler
import com.inktone.domain.service.WebDownloadContext

/** Suite donnée à un téléchargement demandé par une page d'un site web de livres. */
sealed interface WebBookDownloadResult {
    data class Scheduled(val workId: String, val bookTitle: String) : WebBookDownloadResult

    /** Fichier d'un format que l'import ne lit pas (MOBI, AZW3, ZIP…). */
    data object UnsupportedFormat : WebBookDownloadResult

    /** Adresse hors `http(s)` (`blob:`, `data:`) : le téléchargement en tâche de fond ne peut pas la suivre. */
    data object NotDownloadable : WebBookDownloadResult
}

/**
 * Reprend dans la bibliothèque un fichier qu'une page de site web veut télécharger
 * (plan Catalogues web, tâche 1.5) : par le même worker que les livres OPDS, donc
 * le même pipeline d'import (DRM, K7). Le format se juge au nom du fichier, puis au
 * type MIME annoncé ; le titre provisoire, montré le temps du téléchargement, est
 * ce nom sans extension — l'import lit ensuite le vrai titre dans le livre.
 * [pageUrl] et [userAgent] sont ceux de la page qui a demandé le fichier (tâche 1.6).
 */
class DownloadWebBookUseCase(
    private val scheduler: OpdsDownloadScheduler,
) {
    operator fun invoke(
        url: String,
        fileName: String,
        mimeType: String?,
        catalogId: String,
        pageUrl: String? = null,
        userAgent: String? = null,
    ): WebBookDownloadResult {
        val scheme = url.substringBefore(':').lowercase()
        if (scheme != "http" && scheme != "https") return WebBookDownloadResult.NotDownloadable
        if (!isSupported(fileName, mimeType)) return WebBookDownloadResult.UnsupportedFormat

        val title = bookTitleOf(fileName)
        val workId = scheduler.enqueue(url, catalogId, title, WebDownloadContext(pageUrl, userAgent))
        return WebBookDownloadResult.Scheduled(workId, title)
    }

    private fun isSupported(fileName: String, mimeType: String?): Boolean {
        val extension = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        if (extension in SUPPORTED_EXTENSIONS) return true
        val mime = mimeType.orEmpty().substringBefore(';').trim().lowercase()
        return mime in SUPPORTED_MIME_TYPES
    }

    private fun bookTitleOf(fileName: String): String =
        fileName.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { fileName }

    private companion object {
        val SUPPORTED_EXTENSIONS = setOf("epub", "pdf", "txt")
        val SUPPORTED_MIME_TYPES = setOf("application/epub+zip", "application/pdf", "text/plain")
    }
}

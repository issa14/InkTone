package com.inktone.infrastructure.worker

import android.content.Context
import androidx.core.content.FileProvider
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.inktone.domain.model.downloadedFileExtension
import com.inktone.domain.service.OpdsDownloadEvent
import com.inktone.domain.service.OpdsDownloadFailure
import com.inktone.domain.service.OpdsDownloadObserver
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsFileResult
import com.inktone.domain.service.OpdsHttpClient
import com.inktone.domain.service.WebDownloadContext
import com.inktone.domain.service.SeriesRecomputeScheduler
import com.inktone.domain.usecase.ImportPublicationUseCase
import com.inktone.domain.usecase.ImportResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Téléchargement d'un livre OPDS en tâche de fond (Lot 13, tâche 13.3.2) —
 * réutilise le pipeline d'import EPUB existant ([ImportPublicationUseCase],
 * qui détecte le DRM — K7 — et normalise les hrefs — K6), jamais un second
 * chemin. Le fichier est écrit dans le stockage privé de l'app
 * (`getExternalFilesDir`, jamais `MANAGE_EXTERNAL_STORAGE`, K5 respecté) et
 * exposé en `content://` via un `FileProvider` app-scopé.
 *
 * Cycle de vie du fichier : il EST le stockage du livre importé — conservé
 * en cas de succès (le Reader le lit via cette URI), purgé en cas d'échec
 * (DRM, corrompu, format non supporté), de doublon ou d'annulation, pour ne
 * jamais laisser d'orphelin.
 */
@HiltWorker
class OpdsDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val httpClient: OpdsHttpClient,
    private val importPublication: ImportPublicationUseCase,
    private val seriesRecomputeScheduler: SeriesRecomputeScheduler,
    private val downloadObserver: OpdsDownloadObserver,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val href = inputData.getString(KEY_ACQUISITION_HREF) ?: return Result.failure()
        val catalogId = inputData.getString(KEY_CATALOG_ID)
        val bookTitle = inputData.getString(KEY_BOOK_TITLE).orEmpty()
        val webContext = if (inputData.getBoolean(KEY_FROM_WEB_PAGE, false)) {
            WebDownloadContext(inputData.getString(KEY_PAGE_URL), inputData.getString(KEY_USER_AGENT))
        } else {
            null
        }

        // Un dossier par travail : deux livres homonymes ne s'écrasent pas, et une reprise après
        // l'arrêt du processus retrouve et remplace le fichier inachevé.
        val directory = File(File(applicationContext.getExternalFilesDir(null), DIR_DOWNLOADS), id.toString())
        try {
            return downloadAndImport(href, catalogId, bookTitle, webContext, directory)
        } finally {
            // Sans effet tant que le livre y est.
            directory.delete()
        }
    }

    private suspend fun downloadAndImport(
        href: String,
        catalogId: String?,
        bookTitle: String,
        webContext: WebDownloadContext?,
        directory: File,
    ): Result {
        withContext(Dispatchers.IO) { directory.mkdirs() }
        val received = File(directory, RECEIVED_NAME)
        val download = when (val result = httpClient.downloadToFile(href, catalogId, received, webContext)) {
            is OpdsFileResult.Success -> result
            is OpdsFileResult.Failure -> {
                downloadObserver.publish(OpdsDownloadEvent(bookTitle, null, false, causeOf(result.reason)))
                return Result.failure()
            }
        }

        // Le nom porte le format, d'où l'import tire son parseur (audit UX D64), et le titre, seul
        // connu d'un fichier sans métadonnées.
        val file = withContext(Dispatchers.IO) {
            val header = received.inputStream().use { input -> ByteArray(HEADER_BYTES).let { it.copyOf(input.read(it).coerceAtLeast(0)) } }
            val extension = downloadedFileExtension(download.fileName, href, download.mimeType, header)
            File(directory, "${fileStemOf(bookTitle)}.$extension").also { received.renameTo(it) }
        }
        // Le fichier reste le stockage du livre seulement si l'import l'a retenu tel quel : un
        // document converti en EPUB vit ailleurs.
        var keep = false
        try {
            if (isStopped) return Result.failure()
            // L'URI FileProvider app-scopée est acceptée par `persistReadPermission` en no-op.
            val uri = FileProvider.getUriForFile(
                applicationContext,
                "${applicationContext.packageName}.fileprovider",
                file,
            ).toString()
            return when (val result = importPublication(uri)) {
                is ImportResult.Success -> {
                    keep = result.publication.fileUri == uri
                    seriesRecomputeScheduler.schedule()
                    downloadObserver.publish(OpdsDownloadEvent(bookTitle, result.publication.id, true))
                    Result.success()
                }
                is ImportResult.Duplicate -> {
                    downloadObserver.publish(OpdsDownloadEvent(bookTitle, result.existingPublicationId, true))
                    Result.success()
                }
                else -> {
                    downloadObserver.publish(OpdsDownloadEvent(bookTitle, null, false, causeOf(result)))
                    Result.failure()
                }
            }
        } finally {
            if (!keep) file.delete()
        }
    }

    /** Titre sans les caractères qu'un nom de fichier refuse, assez court pour tenir dans 255 octets. */
    private fun fileStemOf(title: String): String =
        title.replace(FORBIDDEN_IN_NAME, " ").replace(Regex("\\s+"), " ").trim(' ', '.').take(MAX_STEM).trim().ifEmpty { "livre" }

    companion object {
        /** Cause d'un échec de téléchargement, nommée par l'écran (audit UX D64). */
        internal fun causeOf(reason: OpdsFailureReason): OpdsDownloadFailure? = when (reason) {
            OpdsFailureReason.UNAUTHORIZED -> OpdsDownloadFailure.CREDENTIALS_REFUSED
            OpdsFailureReason.NOT_FOUND -> OpdsDownloadFailure.FILE_NOT_FOUND
            OpdsFailureReason.NETWORK -> OpdsDownloadFailure.NETWORK
            OpdsFailureReason.RECEIVED_WEB_PAGE -> OpdsDownloadFailure.WEB_PAGE_RECEIVED
            else -> null
        }

        /** Cause d'un échec d'import d'un fichier téléchargé (audit UX D64). */
        internal fun causeOf(result: ImportResult): OpdsDownloadFailure? = when (result) {
            is ImportResult.DrmProtected -> OpdsDownloadFailure.DRM_PROTECTED
            is ImportResult.Corrupted -> OpdsDownloadFailure.CORRUPTED
            is ImportResult.UnsupportedFormat -> OpdsDownloadFailure.UNSUPPORTED_FORMAT
            else -> null
        }

        const val KEY_ACQUISITION_HREF = "acquisition_href"
        const val KEY_CATALOG_ID = "catalog_id"
        const val KEY_BOOK_TITLE = "book_title"

        /** Téléchargement demandé par une page de site web (ADR-033), avec sa page et son User-Agent. */
        const val KEY_FROM_WEB_PAGE = "from_web_page"
        const val KEY_PAGE_URL = "page_url"
        const val KEY_USER_AGENT = "user_agent"
        private const val DIR_DOWNLOADS = "opds_downloads"
        private const val RECEIVED_NAME = "reception.part"
        private const val HEADER_BYTES = 16
        private const val MAX_STEM = 60
        private val FORBIDDEN_IN_NAME = Regex("[\\\\/:*?\"<>|\\x00-\\x1f]")
    }
}

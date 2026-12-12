package com.inktone.infrastructure.worker

import android.content.Context
import androidx.core.content.FileProvider
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.inktone.domain.model.detectPublicationFormat
import com.inktone.domain.model.fileExtension
import com.inktone.domain.service.OpdsDownloadEvent
import com.inktone.domain.service.OpdsDownloadFailure
import com.inktone.domain.service.OpdsDownloadObserver
import com.inktone.domain.service.OpdsDownloadResult
import com.inktone.domain.service.OpdsFailureReason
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
import java.util.UUID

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
 * jamais laisser d'orphelin. Nom unique (UUID) : deux livres homonymes ne
 * s'écrasent pas, et un re-téléchargement du même titre ne supprime pas le
 * fichier du livre déjà importé.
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

        // 1. Téléchargement (annulable de façon coopérative via `isStopped`).
        val download = httpClient.download(href, catalogId, webContext)
        if (download is OpdsDownloadResult.Failure) {
            downloadObserver.publish(OpdsDownloadEvent(bookTitle, null, false, causeOf(download.reason)))
            return Result.failure()
        }
        if (isStopped) return Result.failure()

        // 2. Écriture dans le stockage privé de l'app — nom unique pour ne
        // jamais écraser un autre livre.
        val file = withContext(Dispatchers.IO) {
            val dir = File(applicationContext.getExternalFilesDir(null), DIR_DOWNLOADS)
            dir.mkdirs()
            val bytes = (download as OpdsDownloadResult.Success).bytes
            // Extension déduite de l'adresse puis du contenu : l'import choisit
            // son parseur par l'extension (audit UX D64, un PDF était écrit en .epub).
            val format = detectPublicationFormat(href.substringBefore('?'), bytes.copyOf(minOf(bytes.size, 16)))
            val target = File(dir, "${UUID.randomUUID()}.${format.fileExtension}")
            target.writeBytes(bytes)
            target
        }
        if (isStopped) {
            file.delete() // fichier partiel nettoyé, pas d'import
            return Result.failure()
        }

        // 3. Import via le pipeline EPUB existant — l'URI FileProvider
        // app-scopée est acceptée par `persistReadPermission` en no-op.
        val uri = FileProvider.getUriForFile(
            applicationContext,
            "${applicationContext.packageName}.fileprovider",
            file,
        )
        val result = importPublication(uri.toString())

        return when (result) {
            is ImportResult.Success -> {
                // Le fichier téléchargé est désormais le stockage du livre :
                // il reste en place, le Reader le lit via son URI.
                seriesRecomputeScheduler.schedule()
                downloadObserver.publish(OpdsDownloadEvent(bookTitle, result.publication.id, true))
                Result.success()
            }
            is ImportResult.Duplicate -> {
                // Doublon : le livre existe déjà, ce fichier est orphelin.
                file.delete()
                downloadObserver.publish(OpdsDownloadEvent(bookTitle, result.existingPublicationId, true))
                Result.success()
            }
            else -> {
                // Échec (DRM, corrompu, non supporté) : on purge l'orphelin.
                file.delete()
                downloadObserver.publish(OpdsDownloadEvent(bookTitle, null, false, causeOf(result)))
                Result.failure()
            }
        }
    }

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
    }
}

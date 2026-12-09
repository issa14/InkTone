package com.inktone.infrastructure.worker

import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.inktone.domain.service.OpdsDownloadScheduler
import com.inktone.domain.service.WebDownloadContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémente [OpdsDownloadScheduler] via WorkManager (Lot 13, tâche
 * 13.3.2) — un `WorkRequest` par livre, non chaîné (un téléchargement
 * OPDS est unitaire, contrairement à l'import de bibliothèque qui découpe
 * en lots). Retourne l'identifiant de travail (`request.id`), utilisable
 * pour annuler via `WorkManager.cancelWorkById`.
 */
@Singleton
class WorkManagerOpdsDownloadScheduler @Inject constructor(
    private val workManager: WorkManager,
) : OpdsDownloadScheduler {

    override fun enqueue(
        acquisitionHref: String,
        catalogId: String?,
        bookTitle: String,
        webContext: WebDownloadContext?,
    ): String {
        val data = Data.Builder()
            .putString(OpdsDownloadWorker.KEY_ACQUISITION_HREF, acquisitionHref)
            .putString(OpdsDownloadWorker.KEY_BOOK_TITLE, bookTitle)
            .apply { if (catalogId != null) putString(OpdsDownloadWorker.KEY_CATALOG_ID, catalogId) }
            .apply {
                // Jamais les cookies : le client HTTP les lit dans la vue web au moment voulu.
                if (webContext != null) {
                    putBoolean(OpdsDownloadWorker.KEY_FROM_WEB_PAGE, true)
                    webContext.pageUrl?.let { putString(OpdsDownloadWorker.KEY_PAGE_URL, it) }
                    webContext.userAgent?.let { putString(OpdsDownloadWorker.KEY_USER_AGENT, it) }
                }
            }
            .build()

        val request = OneTimeWorkRequestBuilder<OpdsDownloadWorker>()
            .setInputData(data)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()

        workManager.enqueue(request)
        return request.id.toString()
    }
}

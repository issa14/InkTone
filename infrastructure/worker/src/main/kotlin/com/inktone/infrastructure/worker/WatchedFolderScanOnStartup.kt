package com.inktone.infrastructure.worker

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Vérifie le dossier surveillé à l'ouverture de l'app ; sans dossier, le travail se termine aussitôt.
 * Classe concrète : `InkToneApplication` ne voit pas les contrats du domaine (Blueprint §12.4).
 */
@Singleton
class WatchedFolderScanOnStartup @Inject constructor(
    private val workManager: WorkManager,
) {
    fun start() {
        val request = OneTimeWorkRequestBuilder<WatchedFolderWorker>().build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        const val WORK_NAME = "inktone_watched_folder_scan"
    }
}

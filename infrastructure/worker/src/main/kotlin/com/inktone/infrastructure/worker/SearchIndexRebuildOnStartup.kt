package com.inktone.infrastructure.worker

import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Planifie au démarrage la reconstruction de l'index de recherche ([SearchIndexRebuildWorker]).
 * Travail unique (`KEEP`) : sans reconstruction en attente, il se termine aussitôt.
 *
 * Classe concrète injectée par `InkToneApplication`, qui ne voit pas les contrats du domaine
 * (Blueprint §12.4, même raison que [TextDerivedDataRefreshOnStartup]).
 */
@Singleton
class SearchIndexRebuildOnStartup @Inject constructor(
    private val workManager: WorkManager,
) {
    fun start() {
        val request = OneTimeWorkRequestBuilder<SearchIndexRebuildWorker>()
            .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        const val WORK_NAME = "inktone_search_index_rebuild"
        private const val RETRY_DELAY_SECONDS = 10L
    }
}

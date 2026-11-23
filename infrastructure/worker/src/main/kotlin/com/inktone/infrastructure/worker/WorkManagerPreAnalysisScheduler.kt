package com.inktone.infrastructure.worker

import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.inktone.domain.service.PreAnalysisScheduler
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémentation WorkManager de [PreAnalysisScheduler] : un travail unique par
 * livre (politique `KEEP`) — une demande pendant que la pré-analyse de ce livre
 * est planifiée ou en cours ne la relance pas.
 *
 * Porte aussi le rafraîchissement de fond de toute la bibliothèque
 * ([scheduleRefresh], [WORK_NAME_TEXT_DERIVED_DATA_REFRESH]), déclenché au démarrage.
 * Classe concrète injectée telle quelle par `InkToneApplication` (même raison
 * que `CoverStorageMigration` : `app` ne connaît pas les contrats du domaine,
 * Blueprint §12.4).
 */
@Singleton
class WorkManagerPreAnalysisScheduler @Inject constructor(
    private val workManager: WorkManager,
) : PreAnalysisScheduler {

    override fun schedulePreAnalysis(publicationId: String) {
        val request = OneTimeWorkRequestBuilder<PreAnalyzePublicationWorker>()
            .setInputData(workDataOf(PreAnalyzePublicationWorker.KEY_PUBLICATION_ID to publicationId))
            .build()
        workManager.enqueueUniqueWork("$WORK_NAME_PREANALYZE_PREFIX$publicationId", ExistingWorkPolicy.KEEP, request)
    }

    fun scheduleRefresh() {
        val request = OneTimeWorkRequestBuilder<TextDerivedDataRefreshWorker>()
            // Attente d'un import en cours (voir TextDerivedDataRefreshWorker).
            .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(WORK_NAME_TEXT_DERIVED_DATA_REFRESH, ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        const val WORK_NAME_TEXT_DERIVED_DATA_REFRESH = "inktone_text_derived_data_refresh"
        private const val WORK_NAME_PREANALYZE_PREFIX = "inktone_preanalyze_"
        private const val RETRY_DELAY_SECONDS = 30L
    }
}

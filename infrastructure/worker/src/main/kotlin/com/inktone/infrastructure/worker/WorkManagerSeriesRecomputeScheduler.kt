package com.inktone.infrastructure.worker

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.inktone.domain.service.SeriesRecomputeScheduler
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Regroupe les demandes de passe globale des séries sous un nom de travail unique.
 * `APPEND_OR_REPLACE` : une demande arrive après celle déjà en attente ; une chaîne terminée
 * est remplacée par une passe fraîche.
 */
@Singleton
class WorkManagerSeriesRecomputeScheduler @Inject constructor(
    private val workManager: WorkManager,
) : SeriesRecomputeScheduler {

    override fun schedule() {
        workManager.enqueueUniqueWork(
            WORK_NAME_SERIES_RECOMPUTE,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<SeriesRecomputeWorker>().build(),
        )
    }

    companion object {
        const val WORK_NAME_SERIES_RECOMPUTE = "inktone_series_recompute"
    }
}

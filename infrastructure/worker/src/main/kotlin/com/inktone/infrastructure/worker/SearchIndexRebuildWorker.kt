package com.inktone.infrastructure.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.inktone.domain.service.SearchService
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Fait avancer la reconstruction de l'index de recherche après un changement de sa structure
 * ([SearchService.continueIndexRebuild]). Le travail est découpé en lots reprenables : arrêté par
 * le système (fin de la fenêtre d'exécution, app tuée), il reprend où il s'était arrêté.
 */
@HiltWorker
class SearchIndexRebuildWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val searchService: SearchService,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result =
        if (searchService.continueIndexRebuild { !isStopped }) Result.success() else Result.retry()
}

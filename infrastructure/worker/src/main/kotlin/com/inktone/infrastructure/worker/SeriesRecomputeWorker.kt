package com.inktone.infrastructure.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.inktone.domain.usecase.RecomputeSeriesUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Passe globale des séries après un import, une suppression ou un changement de règles.
 *
 * Travail borné et idempotent : une lecture de la bibliothèque, un calcul pur, et seules les
 * lignes dont la forme dérivée change sont écrites. Le regroupement par WorkManager évite
 * qu'une suppression multiple déclenche autant de passes que de livres.
 */
@HiltWorker
class SeriesRecomputeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val recomputeSeries: RecomputeSeriesUseCase,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val outcome = recomputeSeries()
        return Result.success(
            workDataOf(
                KEY_CHANGED to outcome.changed,
                KEY_SERIES to outcome.series,
            ),
        )
    }

    companion object {
        const val KEY_CHANGED = "series_changed"
        const val KEY_SERIES = "series_count"
    }
}

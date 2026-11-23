package com.inktone.infrastructure.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.inktone.domain.usecase.PreAnalyzePublicationUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Construit la pré-analyse d'un livre ouvert sans elle ([PreAnalyzePublicationUseCase]). Un échec
 * n'est pas retenté : le livre reste lisible par analyse directe, et sa prochaine ouverture
 * redemandera la construction.
 */
@HiltWorker
class PreAnalyzePublicationWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val preAnalyzePublication: PreAnalyzePublicationUseCase,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val publicationId = inputData.getString(KEY_PUBLICATION_ID) ?: return Result.failure()
        return runCatching { preAnalyzePublication(publicationId) }
            .fold(onSuccess = { Result.success() }, onFailure = { Result.failure() })
    }

    companion object {
        const val KEY_PUBLICATION_ID = "publication_id"
    }
}

package com.inktone.infrastructure.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.inktone.domain.usecase.BackfillChapterLengthsUseCase
import com.inktone.domain.usecase.CopyLibraryToPrivateStorageUseCase
import com.inktone.domain.usecase.ReanchorLocatorsUseCase
import com.inktone.domain.usecase.RefreshStalePreAnalysesUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Régénère en tâche de fond les pré-analyses absentes ou périmées
 * ([RefreshStalePreAnalysesUseCase]).
 *
 * Jamais pendant un import : un livre en cours d'import est déjà en base
 * mais n'a pas encore écrit sa pré-analyse — la régénérer en même temps
 * referait le même travail en double. Le worker se replanifie alors
 * (`Result.retry`, backoff du [WorkManagerPreAnalysisScheduler]) jusqu'à la
 * fin de la chaîne d'import. Il n'est volontairement PAS ajouté à cette
 * chaîne : la bannière de progression d'import l'observe, et y
 * compterait une régénération comme un import.
 */
@HiltWorker
class PreAnalysisRefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val copyLibraryToPrivateStorage: CopyLibraryToPrivateStorageUseCase,
    private val refreshStalePreAnalyses: RefreshStalePreAnalysesUseCase,
    private val backfillChapterLengths: BackfillChapterLengthsUseCase,
    private val reanchorLocators: ReanchorLocatorsUseCase,
    private val workManager: WorkManager,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val importInProgress = workManager
            .getWorkInfosForUniqueWorkFlow(WorkManagerImportScheduler.WORK_NAME_IMPORT)
            .first()
            .any { !it.state.isFinished }
        if (importInProgress) return Result.retry()

        // Avant la régénération, qui lirait sinon les livres par leur
        // ancien lien (ADR-028).
        val copies = copyLibraryToPrivateStorage()
        val outcome = refreshStalePreAnalyses()
        outcome.failures.forEach { Log.w(TAG, "Rafraîchissement en échec, plus retenté avant la prochaine version : ${it.title} — ${it.cause}") }
        // APRÈS la régénération : les longueurs de chapitres d'un EPUB se
        // lisent dans sa pré-analyse, qui vient peut-être d'être réécrite.
        val lengths = backfillChapterLengths()
        // Après la régénération : les positions sont ancrées sur le texte à jour (ADR-027).
        val anchors = reanchorLocators()
        return Result.success(
            workDataOf(
                KEY_REFRESHED to outcome.refreshed,
                KEY_ALREADY_FRESH to outcome.alreadyFresh,
                KEY_FAILED to outcome.failed,
                KEY_LENGTHS_FILLED to lengths.filled,
                KEY_LENGTHS_FAILED to lengths.failed,
                KEY_REANCHORED to anchors.reanchored,
                KEY_NOT_REANCHORED to anchors.notReanchored,
                KEY_COPIED to copies.copied,
                KEY_COPY_FAILED to copies.failed,
            ),
        )
    }

    companion object {
        private const val TAG = "PreAnalysisRefresh"
        // Diagnostic uniquement (sortie `Data`, non consommée par l'UI).
        const val KEY_REFRESHED = "refreshed"
        const val KEY_ALREADY_FRESH = "already_fresh"
        const val KEY_FAILED = "failed"
        const val KEY_LENGTHS_FILLED = "lengths_filled"
        const val KEY_LENGTHS_FAILED = "lengths_failed"
        const val KEY_REANCHORED = "reanchored"
        const val KEY_NOT_REANCHORED = "not_reanchored"
        const val KEY_COPIED = "copied"
        const val KEY_COPY_FAILED = "copy_failed"
    }
}

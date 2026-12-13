package com.inktone.infrastructure.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.inktone.domain.usecase.BackfillChapterHeadingsUseCase
import com.inktone.domain.usecase.RecomputeSeriesUseCase
import com.inktone.domain.usecase.BackfillFinishedDatesUseCase
import com.inktone.domain.usecase.BackfillCoverAspectRatiosUseCase
import com.inktone.domain.usecase.BackfillChapterLengthsUseCase
import com.inktone.domain.usecase.CopyLibraryToPrivateStorageUseCase
import com.inktone.domain.service.PreAnalysisStore
import com.inktone.domain.service.SeriesDiagnostics
import com.inktone.domain.usecase.RefreshTextDerivedDataUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Remet à jour en tâche de fond, après un changement de version du parseur ou
 * de l'index, ce qui dérive du texte des livres : index de recherche,
 * longueurs et ancrage des positions ([RefreshTextDerivedDataUseCase]).
 *
 * Jamais pendant un import : un livre en cours d'import est déjà en base mais
 * pas encore indexé — le traiter en même temps referait le même travail en
 * double. Le worker se replanifie alors
 * (`Result.retry`, backoff du [WorkManagerPreAnalysisScheduler]) jusqu'à la
 * fin de la chaîne d'import. Il n'est volontairement PAS ajouté à cette
 * chaîne : la bannière de progression d'import l'observe, et y
 * compterait une régénération comme un import.
 */
@HiltWorker
class TextDerivedDataRefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val copyLibraryToPrivateStorage: CopyLibraryToPrivateStorageUseCase,
    private val refreshTextDerivedData: RefreshTextDerivedDataUseCase,
    private val backfillChapterLengths: BackfillChapterLengthsUseCase,
    private val backfillChapterHeadings: BackfillChapterHeadingsUseCase,
    private val backfillFinishedDates: BackfillFinishedDatesUseCase,
    private val backfillCoverAspectRatios: BackfillCoverAspectRatiosUseCase,
    private val recomputeSeries: RecomputeSeriesUseCase,
    private val preAnalysisStore: PreAnalysisStore,
    private val publicationRepository: com.inktone.domain.repository.PublicationRepository,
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
        // Cache de pré-analyse ramené sous son plafond (lot Stockage allégé) : purge aussi,
        // au premier passage, celle que l'import écrivait pour toute la bibliothèque.
        preAnalysisStore.trimToBudget()
        // Index, longueurs et ancrage des positions (ADR-027), en une passe par livre en retard.
        val outcome = refreshTextDerivedData()
        outcome.failures.forEach { Log.w(TAG, "Rafraîchissement en échec, plus retenté avant la prochaine version : ${it.title} — ${it.cause}") }
        // Longueurs des TXT importés avant qu'elles n'existent.
        val lengths = backfillChapterLengths()
        // Sommaire des livres importés avant qu'il ne soit enregistré ; les livres réanalysés l'ont déjà.
        val headings = backfillChapterHeadings()
        // Date de fin des livres terminés avant qu'elle ne soit enregistrée (MIGRATION_45_46).
        val finishedDated = backfillFinishedDates()
        // Format des couvertures enregistrées avant qu'il ne soit mesuré à l'import (MIGRATION_64_65).
        val covers = backfillCoverAspectRatios()
        // Passe globale des séries : une lecture, un calcul déterministe sur toute la bibliothèque,
        // seules les lignes qui changent sont écrites. Ne touche jamais une surcharge manuelle.
        val series = recomputeSeries()
        // Rapport de la chaîne des séries, sur demande : ses ~380 lignes épuisent sinon le plafond
        // de journal du processus. « adb shell setprop log.tag.SeriesDiagnostics DEBUG », puis
        // « adb logcat -s SeriesDiagnostics:I ». Après le backfill : formes dérivées à jour.
        if (Log.isLoggable(SERIES_DIAGNOSTICS_TAG, Log.DEBUG)) runCatching {
            val report = SeriesDiagnostics.report(publicationRepository.observeAll().first())
            report.lineSequence().forEach { Log.i(SERIES_DIAGNOSTICS_TAG, it) }
            Log.i(TAG, "Rapport des séries journalisé (${report.lineSequence().count()} lignes)")
        }.onFailure { Log.w(TAG, "Rapport des séries indisponible", it) }
        return Result.success(
            workDataOf(
                KEY_REFRESHED to outcome.refreshed,
                KEY_ALREADY_FRESH to outcome.alreadyFresh,
                KEY_FAILED to outcome.failed,
                KEY_LENGTHS_FILLED to lengths.filled,
                KEY_LENGTHS_FAILED to lengths.failed,
                KEY_HEADINGS_FILLED to headings.filled,
                KEY_HEADINGS_FAILED to headings.failed,
                KEY_FINISHED_DATED to finishedDated,
                KEY_COVER_RATIOS_MEASURED to covers.measured,
                KEY_COVER_RATIOS_FAILED to covers.failed,
                KEY_REANCHORED to outcome.reanchored,
                KEY_NOT_REANCHORED to outcome.notReanchored,
                KEY_COPIED to copies.copied,
                KEY_COPY_FAILED to copies.failed,
                KEY_SERIES_CHANGED to series.changed,
                KEY_SERIES_COUNT to series.series,
            ),
        )
    }

    companion object {
        private const val TAG = "TextDerivedDataRefresh"
        private const val SERIES_DIAGNOSTICS_TAG = "SeriesDiagnostics"
        // Diagnostic uniquement (sortie `Data`, non consommée par l'UI).
        const val KEY_REFRESHED = "refreshed"
        const val KEY_ALREADY_FRESH = "already_fresh"
        const val KEY_FAILED = "failed"
        const val KEY_LENGTHS_FILLED = "lengths_filled"
        const val KEY_LENGTHS_FAILED = "lengths_failed"
        const val KEY_HEADINGS_FILLED = "headings_filled"
        const val KEY_HEADINGS_FAILED = "headings_failed"
        const val KEY_FINISHED_DATED = "finished_dated"
        const val KEY_COVER_RATIOS_MEASURED = "cover_ratios_measured"
        const val KEY_COVER_RATIOS_FAILED = "cover_ratios_failed"
        const val KEY_REANCHORED = "reanchored"
        const val KEY_NOT_REANCHORED = "not_reanchored"
        const val KEY_COPIED = "copied"
        const val KEY_COPY_FAILED = "copy_failed"
        const val KEY_SERIES_CHANGED = "series_changed"
        const val KEY_SERIES_COUNT = "series_count"
    }
}

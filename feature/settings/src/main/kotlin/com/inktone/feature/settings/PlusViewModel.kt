package com.inktone.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.model.SyncAccount
import com.inktone.domain.repository.OpdsCatalogRepository
import com.inktone.domain.model.dueForReview
import com.inktone.domain.repository.SyncAccountRepository
import com.inktone.domain.repository.VocabularyRepository
import com.inktone.domain.model.LibraryCounts
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.ObserveLibraryCountsUseCase
import com.inktone.domain.usecase.StatisticsResult
import com.inktone.feature.settings.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Clock
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Onglet Plus (Lot Navigation basse, tâche C.2). Mêmes sources que les écrans
 * qu'il ouvre : statistiques et objectif comme l'écran Statistiques, compte de
 * synchronisation et catalogues comme leurs écrans. Écran sans action propre :
 * ses cartes ne font que naviguer, aucun intent.
 */
@HiltViewModel
class PlusViewModel @Inject constructor(
    getStatistics: GetStatisticsUseCase,
    syncAccountRepository: SyncAccountRepository,
    opdsCatalogRepository: OpdsCatalogRepository,
    observeLibraryCounts: ObserveLibraryCountsUseCase,
    vocabularyRepository: VocabularyRepository,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
    private val clock: Clock,
) : ViewModel() {

    private val _state = MutableStateFlow(PlusUiState())
    val state: StateFlow<PlusUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                // Émet `null` d'abord : les statistiques sont lentes à calculer,
                // Synchronisation, Catalogues et Réglages n'ont pas à les attendre.
                getStatistics().map<StatisticsResult, StatisticsResult?> { it }.onStart { emit(null) },
                syncAccountRepository.observe(),
                opdsCatalogRepository.observeAll().map { it.size },
                observeLibraryCounts(),
                vocabularyRepository.observe().map { it.dueForReview(clock.millis()).size },
            ) { stats, account, catalogCount, library, wordsToReview ->
                buildState(stats, account, catalogCount, library, wordsToReview)
            }.flowOn(dispatcher).collect { _state.value = it }
        }
    }

    private fun buildState(
        stats: StatisticsResult?,
        account: SyncAccount?,
        catalogCount: Int,
        library: LibraryCounts,
        wordsToReview: Int,
    ) = PlusUiState(
        isLoading = false,
        stats = stats?.let { result ->
            val month = YearMonth.now(clock)
            // Les statistiques couvrent les soixante derniers jours : le mois en cours y est entier.
            val days = result.dailyStats.filter { YearMonth.from(LocalDate.parse(it.date)) == month }
            PlusStats(
                month = month,
                monthTotalMinutes = TimeUnit.MILLISECONDS.toMinutes(days.sumOf { it.visualMs + it.ttsMs }),
                monthReadDays = days.count { it.visualMs + it.ttsMs > 0 },
            )
        },
        sync = when {
            account == null -> PlusSyncStatus.NotConfigured
            account.lastAutoSyncFailed -> PlusSyncStatus.Failed
            account.lastSyncAt == null -> PlusSyncStatus.NeverSynced
            else -> PlusSyncStatus.Synced(account.lastSyncAt!!)
        },
        catalogCount = catalogCount,
        library = library,
        wordsToReview = wordsToReview,
    )
}

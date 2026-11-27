package com.inktone.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.designsystem.formatDurationMinutes
import com.inktone.domain.model.SyncAccount
import com.inktone.domain.repository.OpdsCatalogRepository
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.SyncAccountRepository
import com.inktone.domain.usecase.GetStatisticsUseCase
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
import java.time.YearMonth
import com.inktone.core.ui.buildReadingMonth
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
    preferencesRepository: PreferencesRepository,
    syncAccountRepository: SyncAccountRepository,
    opdsCatalogRepository: OpdsCatalogRepository,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _state = MutableStateFlow(PlusUiState())
    val state: StateFlow<PlusUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                // Émet `null` d'abord : les statistiques sont lentes à calculer,
                // Synchronisation, Catalogues et Réglages n'ont pas à les attendre.
                getStatistics().map<StatisticsResult, StatisticsResult?> { it }.onStart { emit(null) },
                preferencesRepository.observe(),
                syncAccountRepository.observe(),
                opdsCatalogRepository.observeAll().map { it.size },
            ) { stats, prefs, account, catalogCount ->
                buildState(stats, prefs.dailyGoalMinutes, account, catalogCount)
            }.flowOn(dispatcher).collect { _state.value = it }
        }
    }

    private fun buildState(
        stats: StatisticsResult?,
        dailyGoalMinutes: Int,
        account: SyncAccount?,
        catalogCount: Int,
    ) = PlusUiState(
        isLoading = false,
        stats = stats?.let {
            PlusStats(
                todayMinutes = it.todayReadingMinutes,
                dailyGoalMinutes = dailyGoalMinutes,
                streakDays = it.currentStreakDays,
                totalReadingFormatted = formatDurationMinutes(TimeUnit.MILLISECONDS.toMinutes(it.totalVisualMs)),
                totalListeningFormatted = formatDurationMinutes(TimeUnit.MILLISECONDS.toMinutes(it.totalTtsMs)),
                averageWpm = it.averageWpm,
                month = LocalDate.now().let { today ->
                    buildReadingMonth(
                        YearMonth.from(today),
                        today,
                        it.dailyStats.associate { day -> LocalDate.parse(day.date) to (day.visualMs + day.ttsMs) / 60_000L },
                        dailyGoalMinutes,
                    )
                },
            )
        },
        sync = when {
            account == null -> PlusSyncStatus.NotConfigured
            account.lastAutoSyncFailed -> PlusSyncStatus.Failed
            account.lastSyncAt == null -> PlusSyncStatus.NeverSynced
            else -> PlusSyncStatus.Synced(account.lastSyncAt!!)
        },
        catalogCount = catalogCount,
    )
}

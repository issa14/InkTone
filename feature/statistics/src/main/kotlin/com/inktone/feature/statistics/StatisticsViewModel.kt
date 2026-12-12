package com.inktone.feature.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.core.ui.durationText
import com.inktone.domain.model.estimatedRemainingReadingMs
import com.inktone.domain.service.ExportFormat
import com.inktone.domain.service.StatisticsExportService
import com.inktone.domain.usecase.CurrentBookState
import com.inktone.domain.usecase.GetCurrentBookUseCase
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.GetPeriodStatisticsUseCase
import com.inktone.domain.usecase.PeriodStatistics
import com.inktone.domain.model.ReadingPeriod
import com.inktone.domain.usecase.StatisticsResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * ViewModel du tableau de bord statistiques (Lot Statistiques Palier 2).
 *
 * Combine les statistiques générales (objectif du jour, série), le livre en
 * cours et celles de la période civile choisie par [onIntent].
 *
 * Le formatage des durées est exécuté sur [Dispatchers.Default] pour
 * ne jamais bloquer le thread UI. L'état est exposé via [stateIn] avec
 * [SharingStarted.WhileSubscribed] (5s de rétention après le dernier
 * abonné) pour éviter de requêter la base si l'app passe en arrière-plan.
 */
@HiltViewModel
class StatisticsViewModel @Inject constructor(
    getStatistics: GetStatisticsUseCase,
    getCurrentBook: GetCurrentBookUseCase,
    private val getPeriodStatistics: GetPeriodStatisticsUseCase,
    private val exportService: StatisticsExportService,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private val _effects = Channel<ExportEvent>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    // Période civile choisie : le mois en cours à l'ouverture.
    private val selectedPeriod = MutableStateFlow<ReadingPeriod>(ReadingPeriod.Month(YearMonth.now(clock)))

    // La période est recalculée à chaque émission des statistiques générales, qui
    // se rafraîchissent pendant une narration (audit UX D34) : le mois en cours suit.
    val state: StateFlow<StatisticsUiState> = combine(
        getStatistics(),
        getCurrentBook(),
        selectedPeriod,
    ) { rawStats, book, period ->
        StatisticsUiState.Ready(
            kpi = rawStats.toKpiState(),
            period = getPeriodStatistics(period).toPeriodState(),
            currentBook = book,
            currentBookRemaining = book?.remainingTime(rawStats.averageWpm),
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatisticsUiState.Loading)

    fun onIntent(intent: StatisticsIntent) {
        val current = selectedPeriod.value
        val today = LocalDate.now(clock)
        selectedPeriod.value = when (intent) {
            StatisticsIntent.ShowMonths -> when (current) {
                is ReadingPeriod.Month -> current
                // L'année en cours s'ouvre sur ce mois-ci, une année passée sur son dernier mois.
                is ReadingPeriod.Year -> ReadingPeriod.Month(monthOpenedFromYear(current.year, today))
            }
            StatisticsIntent.ShowYears -> when (current) {
                is ReadingPeriod.Month -> ReadingPeriod.Year(current.yearMonth.year)
                is ReadingPeriod.Year -> current
            }
            // Jamais au-delà de la période en cours : il n'y a rien à y voir.
            is StatisticsIntent.SelectPeriod -> intent.period.takeIf { !it.start.isAfter(today) } ?: current
        }
    }

    // ───── Formatage ─────

    private fun StatisticsResult.toKpiState() = KpiState(
        totalVisualMinutes = TimeUnit.MILLISECONDS.toMinutes(totalVisualMs),
        totalTtsMinutes = TimeUnit.MILLISECONDS.toMinutes(totalTtsMs),
        booksFinished = booksFinished,
        todayReadingMinutes = todayReadingMinutes,
    )

    private fun duration(ms: Long): UiText = durationText(TimeUnit.MILLISECONDS.toMinutes(ms))

    // ───── Période ─────

    private fun PeriodStatistics.toPeriodState(): PeriodState {
        val totalMs = visualMs + ttsMs
        val today = LocalDate.now(clock)
        val periodName = when (val p = period) {
            is ReadingPeriod.Month -> monthYearText(p.yearMonth, capitalized = false)
            is ReadingPeriod.Year -> UiText.Verbatim(p.year.toString())
        }
        return PeriodState(
            period = period,
            title = when (val p = period) {
                is ReadingPeriod.Month -> monthYearText(p.yearMonth, capitalized = true)
                is ReadingPeriod.Year -> UiText.Verbatim(p.year.toString())
            },
            choices = periodChoices(period, firstReadingDate, today),
            emptyMessage = if (totalMs == 0L) UiText(R.string.stats_no_reading_in, periodName) else null,
            finishedCount = booksRead.count { it.finishedInPeriod },
            total = duration(totalMs),
            listening = ttsMs.takeIf { it > 0 }?.let { UiText(R.string.stats_listening_time, duration(it)) },
            // Rattachée à la lecture à l'écran, seule à la mesurer : sous un total surtout
            // écouté, un chiffre nu laisserait croire l'inverse.
            speed = averageWpm?.let { UiText(R.string.stats_reading_speed, it) },
            books = booksRead.map {
                ShelfBook(
                    it.publicationId, it.title, it.coverUri, duration(it.durationMs),
                    isFinished = it.finishedInPeriod, coverAspectRatio = it.coverAspectRatio,
                )
            },
            journalMonth = when (val p = period) {
                is ReadingPeriod.Month -> p.yearMonth
                is ReadingPeriod.Year -> monthOpenedFromYear(p.year, today)
            },
        )
    }

    /** Du premier mois (ou de la première année) lu à la période en cours ; la période choisie en toutes lettres. */
    private fun periodChoices(selected: ReadingPeriod, firstReadingDate: LocalDate?, today: LocalDate): List<PeriodChoice> {
        val first = firstReadingDate?.takeIf { it.isBefore(today) } ?: today
        return when (selected) {
            is ReadingPeriod.Month -> generateSequence(YearMonth.from(first)) { it.plusMonths(1) }
                .takeWhile { !it.isAfter(YearMonth.from(today)) }
                .map { yearMonth ->
                    val isSelected = yearMonth == selected.yearMonth
                    val label = when {
                        isSelected -> monthYearText(yearMonth, capitalized = true)
                        yearMonth.year == selected.yearMonth.year -> shortMonthText(yearMonth, withYear = false)
                        else -> shortMonthText(yearMonth, withYear = true)
                    }
                    PeriodChoice(ReadingPeriod.Month(yearMonth), label, isSelected)
                }.toList()
            is ReadingPeriod.Year -> (first.year..today.year).map {
                PeriodChoice(ReadingPeriod.Year(it), UiText.Verbatim(it.toString()), it == selected.year)
            }
        }
    }

    /** L'année en cours s'ouvre sur ce mois-ci, une année passée sur son dernier mois. */
    private fun monthOpenedFromYear(year: Int, today: LocalDate): YearMonth =
        if (year == today.year) YearMonth.from(today) else YearMonth.of(year, 12)

    // ───── Livre en cours (formatage, pas de query) ─────

    /** Temps restant estimé — règle et seuils dans `estimatedRemainingReadingMs`. */
    private fun CurrentBookState.remainingTime(averageWpm: Int): UiText? =
        estimatedRemainingReadingMs(totalBookTimeMs, progressPercent, totalChars, averageWpm)?.let(::duration)

    // ───── Export ─────

    fun export(format: ExportFormat) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = when (format) {
                    ExportFormat.CSV -> exportService.exportCsv()
                    ExportFormat.JSON -> exportService.exportJson()
                }
                _effects.send(ExportEvent.Share(file, format))
            } catch (e: Exception) {
                _effects.send(ExportEvent.Error(UiText(R.string.stats_export_failed)))
            }
        }
    }

}

/** Intents de l'écran Statistiques : choix et navigation de la période. */
sealed interface StatisticsIntent {
    data object ShowMonths : StatisticsIntent
    data object ShowYears : StatisticsIntent
    /** Choix d'une période de la frise ; sans effet au-delà de la période en cours. */
    data class SelectPeriod(val period: ReadingPeriod) : StatisticsIntent
}

sealed interface ExportEvent {
    data class Share(val file: File, val format: ExportFormat) : ExportEvent
    data class Error(val message: UiText) : ExportEvent
}
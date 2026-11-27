package com.inktone.feature.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.designsystem.NARROW_NBSP
import com.inktone.core.designsystem.formatDurationMinutes
import com.inktone.domain.model.estimatedRemainingReadingMs
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.service.ExportFormat
import com.inktone.domain.service.StatisticsExportService
import com.inktone.domain.usecase.CurrentBookState
import com.inktone.domain.usecase.GetCurrentBookUseCase
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.GetPeriodStatisticsUseCase
import com.inktone.domain.usecase.PeriodState
import com.inktone.domain.usecase.PeriodStatistics
import com.inktone.domain.usecase.ShelfBook
import com.inktone.domain.usecase.PeriodChoice
import com.inktone.domain.model.ReadingPeriod
import com.inktone.domain.usecase.KpiState
import com.inktone.domain.usecase.StatisticsResult
import com.inktone.domain.usecase.StatisticsUiState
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
import java.time.format.TextStyle
import java.util.Locale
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
    private val preferencesRepository: PreferencesRepository,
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
        preferencesRepository.observe(),
        selectedPeriod,
    ) { rawStats, book, prefs, period ->
        StatisticsUiState.Ready(
            kpi = rawStats.toKpiState(prefs.dailyGoalMinutes),
            period = getPeriodStatistics(period).toPeriodState(),
            currentBook = book?.withRemainingTime(rawStats.averageWpm),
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

    private fun StatisticsResult.toKpiState(dailyGoalMinutes: Int) = KpiState(
        totalVisualTimeFormatted = formatDuration(totalVisualMs),
        totalTtsTimeFormatted = formatDuration(totalTtsMs),
        booksFinished = booksFinished,
        currentStreakDays = currentStreakDays,
        maxStreakDays = maxStreakDays,
        averageWpm = averageWpm,
        todayReadingMinutes = todayReadingMinutes,
        dailyGoalMinutes = dailyGoalMinutes,
        regularityLabel = regularityLabelFor(currentStreakDays, maxStreakDays),
    )

    private fun formatDuration(ms: Long): String = formatDurationMinutes(TimeUnit.MILLISECONDS.toMinutes(ms))

    /**
     * Libellé de régularité de la carte objectif du jour (Tache 7.2),
     * dérivé de la série en cours — jamais un texte constant.
     */
    private fun regularityLabelFor(currentStreakDays: Int, maxStreakDays: Int): String {
        if (currentStreakDays <= 0) return "Lisez aujourd'hui pour commencer une série"
        if (currentStreakDays >= maxStreakDays) return "Votre meilleure série"
        val toBeat = maxStreakDays - currentStreakDays + 1
        return if (toBeat > 1) "Encore $toBeat jours pour battre votre record" else "Encore 1 jour pour battre votre record"
    }

    // ───── Période ─────

    private fun PeriodStatistics.toPeriodState(): PeriodState {
        val totalMs = visualMs + ttsMs
        val today = LocalDate.now(clock)
        val inPeriod = when (val p = period) {
            is ReadingPeriod.Month -> "en ${monthName(p.yearMonth)} ${p.yearMonth.year}"
            is ReadingPeriod.Year -> "en ${p.year}"
        }
        return PeriodState(
            period = period,
            title = when (val p = period) {
                is ReadingPeriod.Month -> monthName(p.yearMonth).replaceFirstChar { it.titlecase(Locale.FRENCH) } + " " + p.yearMonth.year
                is ReadingPeriod.Year -> p.year.toString()
            },
            choices = periodChoices(period, firstReadingDate, today),
            emptyMessage = if (totalMs == 0L) "Aucune lecture $inPeriod" else null,
            booksReadCount = booksRead.size,
            finishedCount = booksRead.count { it.finishedInPeriod },
            totalFormatted = formatDuration(totalMs),
            listening = ttsMs.takeIf { it > 0 }?.let { "${formatDuration(it)} d'écoute" },
            // Rattachée à la lecture à l'écran, seule à la mesurer : sous un total surtout
            // écouté, un chiffre nu laisserait croire l'inverse.
            speed = averageWpm?.let { "$it${NARROW_NBSP}mots/min en lecture" },
            books = booksRead.map {
                ShelfBook(it.publicationId, it.title, it.coverUri, formatDuration(it.durationMs), isFinished = it.finishedInPeriod)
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
                        isSelected -> monthName(yearMonth).replaceFirstChar { it.titlecase(Locale.FRENCH) } + " " + yearMonth.year
                        yearMonth.year == selected.yearMonth.year -> shortMonthName(yearMonth)
                        else -> shortMonthName(yearMonth) + " " + yearMonth.year
                    }
                    PeriodChoice(ReadingPeriod.Month(yearMonth), label, isSelected)
                }.toList()
            is ReadingPeriod.Year -> (first.year..today.year).map {
                PeriodChoice(ReadingPeriod.Year(it), it.toString(), it == selected.year)
            }
        }
    }

    private fun shortMonthName(yearMonth: YearMonth): String =
        yearMonth.month.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.FRENCH).replaceFirstChar { it.titlecase(Locale.FRENCH) }

    /** L'année en cours s'ouvre sur ce mois-ci, une année passée sur son dernier mois. */
    private fun monthOpenedFromYear(year: Int, today: LocalDate): YearMonth =
        if (year == today.year) YearMonth.from(today) else YearMonth.of(year, 12)

    private fun monthName(yearMonth: YearMonth): String =
        yearMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.FRENCH)

    // ───── Livre en cours (formatage, pas de query) ─────

    /** Temps restant estimé — règle et seuils dans `estimatedRemainingReadingMs`. */
    private fun CurrentBookState.withRemainingTime(averageWpm: Int): CurrentBookState {
        val remainingMs = estimatedRemainingReadingMs(totalBookTimeMs, progressPercent, totalChars, averageWpm)
        return copy(remainingTimeFormatted = remainingMs?.let(::formatDuration))
    }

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
                _effects.send(ExportEvent.Error("L'export n'a pas pu être créé."))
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
    data class Error(val message: String) : ExportEvent
}
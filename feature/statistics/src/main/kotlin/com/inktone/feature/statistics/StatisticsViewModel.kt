package com.inktone.feature.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.inktone.domain.usecase.MonthOverview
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
            is StatisticsIntent.OpenMonth -> when (current) {
                is ReadingPeriod.Year -> ReadingPeriod.Month(YearMonth.of(current.year, intent.month))
                is ReadingPeriod.Month -> current
            }
            StatisticsIntent.PreviousPeriod -> current.previous()
            StatisticsIntent.NextPeriod -> current.next().takeIf { !it.start.isAfter(today) } ?: current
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
        val minutesByDate = dailyStats.associate { LocalDate.parse(it.date) to (it.visualMs + it.ttsMs) / 60_000L }
        val inPeriod = when (val p = period) {
            is ReadingPeriod.Month -> "en ${monthName(p.yearMonth)} ${p.yearMonth.year}"
            is ReadingPeriod.Year -> "en ${p.year}"
        }
        val summary = when {
            totalMs == 0L -> "Aucune lecture $inPeriod"
            booksRead.isEmpty() -> "${formatDuration(totalMs)} de lecture"
            else -> "${booksRead.size} ${if (booksRead.size == 1) "livre lu" else "livres lus"} · ${formatDuration(totalMs)}"
        }
        // La vitesse est rattachée à la lecture à l'écran, seule à la mesurer :
        // sous un total surtout écouté, un chiffre nu laisserait croire l'inverse.
        val detail = listOfNotNull(
            ttsMs.takeIf { it > 0 }?.let { "dont ${formatDuration(it)} d'écoute" },
            averageWpm?.let { "$it mots/min en lecture" },
        ).joinToString(" · ").ifEmpty { null }
        return PeriodState(
            period = period,
            title = when (val p = period) {
                is ReadingPeriod.Month -> monthName(p.yearMonth).replaceFirstChar { it.titlecase(Locale.FRENCH) } + " " + p.yearMonth.year
                is ReadingPeriod.Year -> p.year.toString()
            },
            canGoNext = !period.next().start.isAfter(today),
            summary = summary,
            detail = detail,
            books = booksRead.map { ShelfBook(it.publicationId, it.title, it.coverUri, formatDuration(it.durationMs)) },
            months = (period as? ReadingPeriod.Year)?.let { monthOverviews(it.year, minutesByDate, today) }.orEmpty(),
            journalMonth = when (val p = period) {
                is ReadingPeriod.Month -> p.yearMonth
                is ReadingPeriod.Year -> monthOpenedFromYear(p.year, today)
            },
        )
    }

    private fun PeriodStatistics.monthOverviews(year: Int, minutesByDate: Map<LocalDate, Long>, today: LocalDate): List<MonthOverview> =
        monthlyTotalsMs.mapIndexed { index, totalMs ->
            val yearMonth = YearMonth.of(year, index + 1)
            val readDays = minutesByDate.count { (date, minutes) -> YearMonth.from(date) == yearMonth && minutes > 0 }
            val name = monthName(yearMonth).replaceFirstChar { it.titlecase(Locale.FRENCH) }
            MonthOverview(
                month = index + 1,
                totalMs = totalMs,
                readDays = readDays,
                isCurrent = yearMonth == YearMonth.from(today),
                isFuture = yearMonth.isAfter(YearMonth.from(today)),
                description = when {
                    yearMonth.isAfter(YearMonth.from(today)) -> "$name : à venir"
                    totalMs == 0L -> "$name : aucune lecture"
                    else -> "$name : ${formatDuration(totalMs)}, $readDays ${if (readDays == 1) "jour" else "jours"} de lecture"
                },
            )
        }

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
    /** Depuis la vue Année : ouvre le mois [month] (1 à 12) de cette année. */
    data class OpenMonth(val month: Int) : StatisticsIntent {
        init {
            require(month in 1..12) { "month doit être compris entre 1 et 12" }
        }
    }
    data object PreviousPeriod : StatisticsIntent
    /** Sans effet sur la période en cours. */
    data object NextPeriod : StatisticsIntent
}

sealed interface ExportEvent {
    data class Share(val file: File, val format: ExportFormat) : ExportEvent
    data class Error(val message: String) : ExportEvent
}
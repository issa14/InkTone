package com.inktone.feature.statistics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.designsystem.formatDurationMinutes
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.usecase.GetReadingJournalUseCase
import com.inktone.domain.usecase.JournalBook
import com.inktone.domain.usecase.ReadingJournal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

/** État du journal de lecture : une année, ses mois et les livres de chaque jour. */
sealed interface ReadingJournalUiState {
    data object Loading : ReadingJournalUiState

    /**
     * @property focusMonth mois (1 à 12) sur lequel l'écran s'ouvre.
     * @property months de janvier au mois en cours pour l'année en cours, les douze sinon.
     * @property selectedDay jour dont le panneau est ouvert, `null` sinon.
     */
    data class Ready(
        val year: Int,
        val canGoNextYear: Boolean,
        val focusMonth: Int,
        val months: List<JournalMonth>,
        val selectedDay: SelectedJournalDay? = null,
    ) : ReadingJournalUiState
}

/** Panneau d'un jour : « Mercredi 18 novembre », et ses livres avec le temps passé ce jour-là. */
data class SelectedJournalDay(
    val title: String,
    val books: List<SelectedJournalBook>,
)

data class SelectedJournalBook(
    val publicationId: String,
    val title: String,
    val coverUri: String?,
    val durationFormatted: String,
)

data class JournalMonth(
    val month: Int,
    val title: String,
    /** Cases vides avant le 1er, semaines du lundi au dimanche. */
    val leadingBlanks: Int,
    val days: List<JournalDay>,
)

data class JournalDay(
    val date: LocalDate,
    val isToday: Boolean,
    val isFuture: Boolean,
    val goalReached: Boolean,
    /** Du plus lu au moins lu ce jour-là. */
    val books: List<JournalBook>,
)

/** Intents du journal de lecture. */
sealed interface ReadingJournalIntent {
    data object PreviousYear : ReadingJournalIntent
    /** Sans effet sur l'année en cours. */
    data object NextYear : ReadingJournalIntent
    /** Ouvre le panneau du jour ; sans effet sur un jour sans livre. */
    data class SelectDay(val date: LocalDate) : ReadingJournalIntent
    data object DismissDay : ReadingJournalIntent
}

@HiltViewModel
class ReadingJournalViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getReadingJournal: GetReadingJournalUseCase,
    preferencesRepository: PreferencesRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private val today = LocalDate.now(clock)
    private val openedOn = YearMonth.of(
        savedStateHandle.get<Int>("year") ?: today.year,
        savedStateHandle.get<Int>("month") ?: today.monthValue,
    )
    private val selectedYear = MutableStateFlow(openedOn.year)
    private val selectedDate = MutableStateFlow<LocalDate?>(null)

    // Le journal ne se recharge qu'au changement d'année ; ouvrir un jour ne fait que le relire.
    private val journal = combine(selectedYear, preferencesRepository.observe()) { year, prefs ->
        getReadingJournal(year).toUiState(prefs.dailyGoalMinutes)
    }

    val state: StateFlow<ReadingJournalUiState> = combine(journal, selectedDate) { ready, date ->
        ready.copy(selectedDay = date?.let { ready.dayPanel(it) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingJournalUiState.Loading)

    fun onIntent(intent: ReadingJournalIntent) {
        when (intent) {
            ReadingJournalIntent.PreviousYear -> changeYear(selectedYear.value - 1)
            ReadingJournalIntent.NextYear -> if (selectedYear.value < today.year) changeYear(selectedYear.value + 1)
            is ReadingJournalIntent.SelectDay -> selectedDate.value = intent.date
            ReadingJournalIntent.DismissDay -> selectedDate.value = null
        }
    }

    private fun changeYear(year: Int) {
        selectedDate.value = null
        selectedYear.value = year
    }

    private fun ReadingJournalUiState.Ready.dayPanel(date: LocalDate): SelectedJournalDay? {
        val books = months.firstOrNull { it.month == date.monthValue && date.year == year }
            ?.days?.firstOrNull { it.date == date }?.books
            ?.takeIf { it.isNotEmpty() } ?: return null
        val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, Locale.FRENCH)
            .replaceFirstChar { it.titlecase(Locale.FRENCH) }
        val month = date.month.getDisplayName(TextStyle.FULL, Locale.FRENCH)
        return SelectedJournalDay(
            title = "$weekday ${date.dayOfMonth} $month",
            books = books.map {
                SelectedJournalBook(it.publicationId, it.title, it.coverUri, formatDurationMinutes(it.durationMs / 60_000L))
            },
        )
    }

    private fun ReadingJournal.toUiState(dailyGoalMinutes: Int): ReadingJournalUiState.Ready {
        val lastMonth = if (year == today.year) today.monthValue else 12
        val goal = dailyGoalMinutes.coerceAtLeast(1).toLong()
        val months = (1..lastMonth).map { monthNumber ->
            val yearMonth = YearMonth.of(year, monthNumber)
            JournalMonth(
                month = monthNumber,
                title = yearMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.FRENCH)
                    .replaceFirstChar { it.titlecase(Locale.FRENCH) },
                leadingBlanks = yearMonth.atDay(1).dayOfWeek.value - 1,
                days = (1..yearMonth.lengthOfMonth()).map { day ->
                    val date = yearMonth.atDay(day)
                    JournalDay(
                        date = date,
                        isToday = date == today,
                        isFuture = date.isAfter(today),
                        goalReached = (minutesByDate[date] ?: 0L) >= goal,
                        books = booksByDate[date].orEmpty(),
                    )
                },
            )
        }
        // L'année ouverte depuis un mois précis s'ouvre sur lui ; une autre, sur son dernier mois affiché.
        val focus = if (year == openedOn.year) openedOn.monthValue.coerceAtMost(lastMonth) else lastMonth
        return ReadingJournalUiState.Ready(year, canGoNextYear = year < today.year, focusMonth = focus, months = months)
    }
}

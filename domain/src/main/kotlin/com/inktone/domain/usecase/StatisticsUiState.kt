package com.inktone.domain.usecase

import com.inktone.domain.model.ReadingPeriod
import java.time.YearMonth

/**
 * État du tableau de bord statistiques (Lot Statistiques Palier 2).
 *
 * UDF strict : un seul état immuable par écran. Le ViewModel le produit
 * via `combine()` entre les stats brutes et la publication en cours,
 * avec `stateIn(WhileSubscribed(5000))`.
 */
sealed interface StatisticsUiState {
    data object Loading : StatisticsUiState
    data class Ready(
        val kpi: KpiState,
        val period: PeriodState,
        val currentBook: CurrentBookState?,
    ) : StatisticsUiState
}

/**
 * Totaux généraux, qui ne servent plus qu'à reconnaître un compte sans aucune lecture
 * (audit UX C13) : l'objectif du jour et la série vivent dans l'onglet Lecture.
 * Durées déjà formatées par le ViewModel.
 */
data class KpiState(
    val totalVisualTimeFormatted: String,
    val totalTtsTimeFormatted: String,
    val booksFinished: Int,
    val todayReadingMinutes: Long,
)

/**
 * Période choisie et son résumé, déjà formatés par le ViewModel.
 *
 * @property title « Novembre 2026 » ou « 2026 ».
 * @property choices périodes proposées au choix, de la plus ancienne lue à la période en cours.
 * @property emptyMessage « Aucune lecture en novembre 2026 » pour une période vide, `null` sinon :
 *   le résumé en colonnes n'est alors pas affiché.
 * @property booksReadCount livres lus, terminés compris.
 * @property finishedCount livres terminés dans la période.
 * @property totalFormatted temps de lecture et d'écoute de la période (« 51 h 05 »).
 * @property listening « 45 h 21 d'écoute », `null` sans écoute.
 * @property speed « 235 mots/min en lecture », `null` sans lecture à l'écran mesurée.
 * @property books livres lus dans la période, du plus lu au moins lu.
 * @property journalMonth mois sur lequel s'ouvre le journal de lecture depuis cette période.
 */
data class PeriodState(
    val period: ReadingPeriod,
    val title: String,
    val choices: List<PeriodChoice>,
    val emptyMessage: String?,
    val booksReadCount: Int,
    val finishedCount: Int,
    val totalFormatted: String,
    val listening: String?,
    val speed: String?,
    val books: List<ShelfBook>,
    val journalMonth: YearMonth,
)

/**
 * Période de la frise : [label] court (« Oct. », « Déc. 2025 », « 2025 »), le nom
 * complet pour la période choisie, qui se lit sans le reste de l'écran.
 */
data class PeriodChoice(
    val period: ReadingPeriod,
    val label: String,
    val isSelected: Boolean,
)

/** Livre de l'étagère : sa couverture, le temps passé dessus dans la période (« 23 h 10 ») et s'il y a été terminé. */
data class ShelfBook(
    val id: String,
    val title: String,
    val coverUri: String?,
    val durationFormatted: String,
    val isFinished: Boolean = false,
)

/**
 * Section 3 — Carte résumé du Livre en cours.
 *
 * Peut être null s'il n'y a aucune session en base (pas de livre en cours).
 */
data class CurrentBookState(
    val id: String,
    val title: String,
    val coverUri: String?,
    /** Progression 0..1 (`Publication.progressionAt`), `null` si inconnue. */
    val progressPercent: Float?,
    val totalBookTimeMs: Long = 0,
    /** Longueur du livre en caractères (`ChapterLengths.total`), `null` si inconnue. */
    val totalChars: Int? = null,
    val remainingTimeFormatted: String?,
)

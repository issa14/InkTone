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
 * Section 1 — KPIs & Objectifs.
 *
 * Les durées sont déjà formatées par le ViewModel sur Dispatchers.Default
 * (ex: "14h 32m"). Le composable UI reçoit des Strings prêtes à afficher.
 */
data class KpiState(
    val totalVisualTimeFormatted: String,
    val totalTtsTimeFormatted: String,
    val booksFinished: Int,
    val currentStreakDays: Int,
    val maxStreakDays: Int,
    /**
     * Vitesse de lecture en mots par minute, mesurée sur la seule lecture
     * visuelle. `0` tant qu'aucune session visuelle n'a été enregistrée —
     * l'écran affiche alors un tiret plutôt qu'un zéro, qui se lirait comme
     * une mesure.
     */
    val averageWpm: Int,
    val todayReadingMinutes: Long,
    val dailyGoalMinutes: Int,
    /** Libellé de régularité de la carte objectif du jour (Tache 7.2). */
    val regularityLabel: String,
)

/**
 * Période choisie et son résumé, déjà formatés par le ViewModel.
 *
 * @property title « Novembre 2026 » ou « 2026 ».
 * @property canGoNext faux sur la période en cours : il n'y a rien à voir au-delà.
 * @property emptyMessage « Aucune lecture en novembre 2026 » pour une période vide, `null` sinon :
 *   le résumé en colonnes n'est alors pas affiché.
 * @property booksReadCount livres lus, terminés compris.
 * @property finishedCount livres terminés dans la période.
 * @property totalFormatted temps de lecture et d'écoute de la période (« 51 h 05 »).
 * @property listening « 45 h 21 d'écoute », `null` sans écoute.
 * @property speed « 235 mots/min en lecture », `null` sans lecture à l'écran mesurée.
 * @property books livres lus dans la période, du plus lu au moins lu.
 * @property months pour une année, ses douze mois de janvier à décembre ; vide pour un mois.
 * @property journalMonth mois sur lequel s'ouvre le journal de lecture depuis cette période.
 */
data class PeriodState(
    val period: ReadingPeriod,
    val title: String,
    val canGoNext: Boolean,
    val emptyMessage: String?,
    val booksReadCount: Int,
    val finishedCount: Int,
    val totalFormatted: String,
    val listening: String?,
    val speed: String?,
    val books: List<ShelfBook>,
    val months: List<MonthOverview>,
    val journalMonth: YearMonth,
)

/**
 * Un mois dans la vue Année : son temps (hauteur de la barre) et ses jours lus.
 *
 * @property totalMs temps lu et écouté dans le mois.
 * @property description annonce TalkBack, « Novembre : 51 h 04, 12 jours de lecture ».
 */
data class MonthOverview(
    val month: Int,
    val totalMs: Long,
    val readDays: Int,
    val isCurrent: Boolean,
    val isFuture: Boolean,
    val description: String,
) {
    init {
        require(month in 1..12) { "month doit être compris entre 1 et 12" }
    }
}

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

package com.inktone.feature.statistics

import com.inktone.core.ui.UiText
import com.inktone.domain.model.ReadingPeriod
import com.inktone.domain.usecase.CurrentBookState
import java.time.YearMonth

/**
 * État du tableau de bord statistiques : un seul état immuable, produit par
 * `combine()` entre les statistiques brutes et le livre en cours. Les textes sont des
 * [UiText], résolus à l'affichage dans la langue de l'interface.
 */
sealed interface StatisticsUiState {
    data object Loading : StatisticsUiState
    data class Ready(
        val kpi: KpiState,
        val period: PeriodState,
        val currentBook: CurrentBookState?,
        /** Temps restant estimé du livre en cours, `null` sans estimation possible. */
        val currentBookRemaining: UiText? = null,
    ) : StatisticsUiState
}

/**
 * Totaux généraux, qui ne servent plus qu'à reconnaître un compte sans aucune lecture
 * (audit UX C13) : l'objectif du jour et la série vivent dans l'onglet Lecture.
 */
data class KpiState(
    val totalVisualMinutes: Long,
    val totalTtsMinutes: Long,
    val booksFinished: Int,
    val todayReadingMinutes: Long,
)

/**
 * Période choisie et son résumé.
 *
 * @property title « Novembre 2026 » ou « 2026 ».
 * @property choices périodes proposées au choix, de la plus ancienne lue à la période en cours.
 * @property emptyMessage « Aucune lecture en novembre 2026 » pour une période vide, `null` sinon :
 *   le résumé en colonnes n'est alors pas affiché.
 * @property booksReadCount livres lus, terminés compris.
 * @property finishedCount livres terminés dans la période.
 * @property total temps de lecture et d'écoute de la période (« 51 h 05 »).
 * @property listening « 45 h 21 d'écoute », `null` sans écoute.
 * @property speed « 235 mots/min en lecture », `null` sans lecture à l'écran mesurée.
 * @property books livres lus dans la période, du plus lu au moins lu.
 * @property journalMonth mois sur lequel s'ouvre le journal de lecture depuis cette période.
 */
data class PeriodState(
    val period: ReadingPeriod,
    val title: UiText,
    val choices: List<PeriodChoice>,
    val emptyMessage: UiText?,
    val booksReadCount: Int,
    val finishedCount: Int,
    val total: UiText,
    val listening: UiText?,
    val speed: UiText?,
    val books: List<ShelfBook>,
    val journalMonth: YearMonth,
)

/**
 * Période de la frise : [label] court (« Oct. », « Déc. 2025 », « 2025 »), le nom
 * complet pour la période choisie, qui se lit sans le reste de l'écran.
 */
data class PeriodChoice(
    val period: ReadingPeriod,
    val label: UiText,
    val isSelected: Boolean,
)

/** Livre de l'étagère : sa couverture, le temps passé dessus dans la période (« 23 h 10 ») et s'il y a été terminé. */
data class ShelfBook(
    val id: String,
    val title: String,
    val coverUri: String?,
    val duration: UiText,
    val isFinished: Boolean = false,
)

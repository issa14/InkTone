package com.inktone.feature.library

import com.inktone.domain.model.Publication

/**
 * Écran Lecture, onglet de départ (Lot Navigation basse, palier B) : le livre
 * en cours en grand, l'objectif du jour et les livres récemment ouverts.
 */
data class ReadingHomeUiState(
    val isLoading: Boolean = true,
    /** Vrai dès qu'un livre est importé : distingue « bibliothèque vide » de « aucun livre ouvert ». */
    val hasBooks: Boolean = false,
    /** Livre de reprise (`resumePublication`, même règle que les Statistiques) : le dernier ouvert non terminé. */
    val currentBook: Publication? = null,
    /** Progression du livre en cours, `null` si inconnue (aucun chiffre plutôt que « 0 % »). */
    val currentBookProgressPercent: Int? = null,
    /** Temps restant estimé, déjà formaté ; `null` sans estimation honnête. */
    val remainingTimeFormatted: String? = null,
    val isCurrentBookNarrating: Boolean = false,
    val goal: DailyGoalState? = null,
    /** Règle de Récents (livres entamés, ouverture décroissante, 30 au plus), livre en cours exclu. */
    val recentBooks: List<Publication> = emptyList(),
    val progressMap: Map<String, Int> = emptyMap(),
)

data class DailyGoalState(
    val todayMinutes: Long,
    val goalMinutes: Int,
    val streakDays: Int,
    /** Plus longue série atteinte ; l'objectif du jour ne s'affiche plus qu'ici, record compris. */
    val recordDays: Int = 0,
) {
    val isReached: Boolean get() = todayMinutes >= goalMinutes
}

sealed interface ReadingHomeIntent {
    data object ContinueReading : ReadingHomeIntent
    data object ToggleListening : ReadingHomeIntent
    data class OpenPublication(val publicationId: String) : ReadingHomeIntent
}

sealed interface ReadingHomeEffect {
    data class NavigateToReader(val publicationId: String) : ReadingHomeEffect
}

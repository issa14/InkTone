package com.inktone.feature.library

import com.inktone.domain.usecase.NaturalVoiceOffer
import com.inktone.domain.model.Publication

/**
 * Écran Lecture, onglet de départ (Lot Navigation basse, palier B) : le livre
 * en cours en grand, l'objectif du jour et les livres récemment ouverts. Sans livre en cours,
 * la même carte montre le dernier livre terminé, ou le livre à commencer.
 */
data class ReadingHomeUiState(
    val isLoading: Boolean = true,
    /** Faux : bibliothèque vide. Vrai : l'un de [currentBook], [finishedBook] ou [suggestedBook] est connu. */
    val hasBooks: Boolean = false,
    /** Livre de reprise (`resumePublication`, même règle que les Statistiques) : le dernier ouvert non terminé. */
    val currentBook: Publication? = null,
    /** Dernier livre ouvert, quand tous ceux ouverts sont terminés. */
    val finishedBook: Publication? = null,
    /** Dernier importé, quand aucun livre n'a encore été ouvert. */
    val suggestedBook: Publication? = null,
    /** Au moins un livre jamais commencé : « Choisir un livre » ouvre alors les non lus. */
    val hasUnreadBooks: Boolean = false,
    /** Progression du livre en cours, `null` si inconnue (aucun chiffre plutôt que « 0 % »). */
    val currentBookProgressPercent: Int? = null,
    /** Temps restant estimé, déjà formaté ; `null` sans estimation honnête. */
    val remainingMinutes: Long? = null,
    val isCurrentBookNarrating: Boolean = false,
    /** `null` avant la première lecture : « 0 min » n'accueillerait personne. */
    val goal: DailyGoalState? = null,
    /** Règle de Récents (livres entamés, ouverture décroissante, 30 au plus), livre de la carte exclu. */
    val recentBooks: List<Publication> = emptyList(),
    /** Autres livres importés, à côté de [suggestedBook] seulement. */
    val newBooks: List<Publication> = emptyList(),
    val progressMap: Map<String, Int> = emptyMap(),
    /** Voix naturelle à proposer avant de narrer [PendingVoiceOffer.publicationId] (audit UX 2). */
    val voiceOffer: PendingVoiceOffer? = null,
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

/** Proposition en attente de réponse, et le livre dont elle retient la narration. */
data class PendingVoiceOffer(val offer: NaturalVoiceOffer, val publicationId: String)

sealed interface ReadingHomeIntent {
    data object ContinueReading : ReadingHomeIntent
    data object ToggleListening : ReadingHomeIntent
    /** Réponse à la proposition : les deux choix lancent la narration retenue. */
    data class AnswerVoiceOffer(val install: Boolean) : ReadingHomeIntent
    /** Feuille fermée sans choix : rien n'est lancé, la proposition reviendra. */
    data object DismissVoiceOffer : ReadingHomeIntent
    data class OpenPublication(val publicationId: String) : ReadingHomeIntent
}

sealed interface ReadingHomeEffect {
    data class NavigateToReader(val publicationId: String) : ReadingHomeEffect
}

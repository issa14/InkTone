package com.inktone.feature.settings

import com.inktone.core.ui.ReadingMonth

/**
 * Onglet Plus (Lot Navigation basse, palier C, D7) : un aperçu vivant de
 * chaque entrée — statistiques, synchronisation, catalogues — plutôt qu'une
 * simple liste de liens.
 */
data class PlusUiState(
    val isLoading: Boolean = true,
    /** `null` tant que les statistiques se calculent : les autres cartes n'attendent pas. */
    val stats: PlusStats? = null,
    val sync: PlusSyncStatus = PlusSyncStatus.NotConfigured,
    val catalogCount: Int = 0,
)

data class PlusStats(
    val todayMinutes: Long,
    val dailyGoalMinutes: Int,
    val streakDays: Int,
    val totalReadingFormatted: String,
    val totalListeningFormatted: String,
    /** `0` tant qu'aucune lecture visuelle n'est mesurée : l'écran affiche un tiret. */
    val averageWpm: Int,
    /** Jours lus du mois en cours, pour le calendrier de la carte. */
    val month: ReadingMonth? = null,
) {
    val isGoalReached: Boolean get() = todayMinutes >= dailyGoalMinutes
}

sealed interface PlusSyncStatus {
    data object NotConfigured : PlusSyncStatus
    data object NeverSynced : PlusSyncStatus
    data class Synced(val at: Long) : PlusSyncStatus
    data object Failed : PlusSyncStatus
}

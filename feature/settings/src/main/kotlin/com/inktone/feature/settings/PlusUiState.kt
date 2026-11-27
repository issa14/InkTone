package com.inktone.feature.settings


/**
 * Onglet Plus : un menu dont chaque ligne mène ailleurs et en donne un aperçu d'une ligne.
 * L'objectif du jour n'y figure pas : il vit dans l'onglet Lecture.
 */
data class PlusUiState(
    val isLoading: Boolean = true,
    /** `null` tant que les statistiques se calculent : les autres cartes n'attendent pas. */
    val stats: PlusStats? = null,
    val sync: PlusSyncStatus = PlusSyncStatus.NotConfigured,
    val catalogCount: Int = 0,
)

/** Aperçu du mois en cours, pour les lignes Statistiques et Calendrier de lecture. */
data class PlusStats(
    /** « novembre ». */
    val monthName: String,
    /** Temps lu et écouté dans le mois (« 51 h 05 »). */
    val monthTotalFormatted: String,
    val monthReadDays: Int,
)

sealed interface PlusSyncStatus {
    data object NotConfigured : PlusSyncStatus
    data object NeverSynced : PlusSyncStatus
    data class Synced(val at: Long) : PlusSyncStatus
    data object Failed : PlusSyncStatus
}

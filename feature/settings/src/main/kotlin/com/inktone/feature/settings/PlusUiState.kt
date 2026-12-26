package com.inktone.feature.settings

import com.inktone.domain.model.LibraryCounts
import java.time.YearMonth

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
    /** `null` avant le premier chargement de la bibliothèque. */
    val library: LibraryCounts? = null,
    /** Mots du carnet à réviser maintenant. */
    val wordsToReview: Int = 0,
)

/** Aperçu du mois en cours, pour les lignes Statistiques et Calendrier de lecture. */
data class PlusStats(
    /** Mois en cours, nommé à l'affichage dans la langue de l'interface. */
    val month: YearMonth,
    /** Temps lu et écouté dans le mois, en minutes. */
    val monthTotalMinutes: Long,
    val monthReadDays: Int,
)

sealed interface PlusSyncStatus {
    data object NotConfigured : PlusSyncStatus
    data object NeverSynced : PlusSyncStatus
    data class Synced(val at: Long) : PlusSyncStatus
    data object Failed : PlusSyncStatus
}

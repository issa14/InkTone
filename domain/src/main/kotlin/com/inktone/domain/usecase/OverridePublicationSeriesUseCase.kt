package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository

/**
 * Surcharge manuelle de la série d'un livre : décision de l'utilisateur, qui prime ensuite sur
 * toute dérivation (import, backfill). `seriesName = null` retire le livre de sa série.
 *
 * Le nom saisi devient la donnée de référence ; la clé et le statut sont recalculés une fois
 * pour que le regroupement et le filtre restent cohérents.
 */
class OverridePublicationSeriesUseCase(
    private val publicationRepository: PublicationRepository,
) {
    suspend operator fun invoke(publicationId: String, seriesName: String?, seriesIndex: Float? = null) {
        val trimmed = seriesName?.trim()?.takeIf { it.isNotEmpty() }
        require(seriesIndex == null || seriesIndex >= 0f) { "seriesIndex doit être positif ou nul" }
        publicationRepository.overrideSeries(publicationId, trimmed, if (trimmed == null) null else seriesIndex)
    }
}

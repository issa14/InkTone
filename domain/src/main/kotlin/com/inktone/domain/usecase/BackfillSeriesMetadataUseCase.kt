package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.SeriesNormalizer
import kotlinx.coroutines.flow.first

/**
 * Calcule et enregistre la forme dérivée des séries (clé de regroupement, nom affiché, statut)
 * des livres importés avant ces colonnes (`MIGRATION_62_63`).
 *
 * Idempotent et reprenable : un livre déjà dérivé à la version courante est ignoré, ce qui rend
 * l'exécution sans effet à la deuxième passe. Une surcharge manuelle
 * ([com.inktone.domain.model.Publication.seriesManualOverride]) n'est jamais réécrite : seule sa
 * version avance, pour que le livre quitte la file.
 *
 * Une seule lecture de la bibliothèque, pas une requête par livre (K8).
 */
class BackfillSeriesMetadataUseCase(
    private val publicationRepository: PublicationRepository,
) {

    data class Outcome(val filled: Int, val overridden: Int)

    suspend operator fun invoke(): Outcome {
        var filled = 0
        var overridden = 0
        for (publication in publicationRepository.observeAll().first()) {
            if (publication.seriesDerivedVersion >= SeriesNormalizer.DERIVATION_VERSION) continue
            if (publication.seriesManualOverride) {
                publicationRepository.setDerivedSeries(
                    id = publication.id,
                    normalizedKey = publication.seriesNormalizedKey,
                    displayName = publication.seriesDisplayName,
                    status = publication.seriesStatus,
                    version = SeriesNormalizer.DERIVATION_VERSION,
                )
                overridden++
                continue
            }
            val canonical = SeriesNormalizer.canonicalize(
                raw = publication.seriesName,
                metadataIndex = publication.seriesIndex,
                authors = publication.authors,
            )
            publicationRepository.setDerivedSeries(
                id = publication.id,
                normalizedKey = canonical?.normalizedKey,
                displayName = canonical?.displayName,
                status = canonical?.status,
                version = SeriesNormalizer.DERIVATION_VERSION,
                extractedIndex = canonical?.index,
            )
            filled++
        }
        return Outcome(filled = filled, overridden = overridden)
    }
}

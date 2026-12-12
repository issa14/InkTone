package com.inktone.domain.usecase

import com.inktone.domain.model.SeriesStatus
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.SeriesInference
import com.inktone.domain.service.SeriesNormalizer
import kotlinx.coroutines.flow.first

/**
 * Calcule et enregistre la forme dérivée des séries (clé de regroupement, nom affiché, statut)
 * des livres importés avant ces colonnes (`MIGRATION_62_63`), puis devine une série pour ceux
 * dont le fichier n'en déclare aucune ([SeriesInference]).
 *
 * Idempotent et reprenable : un livre déjà dérivé à la version courante est ignoré, ce qui rend
 * l'exécution sans effet à la deuxième passe. Une surcharge manuelle
 * ([com.inktone.domain.model.Publication.seriesManualOverride]) n'est jamais réécrite : seule sa
 * version avance, pour que le livre quitte la file.
 *
 * Une déduction n'écrit jamais `seriesName` : elle ne remplace pas une métadonnée, elle propose
 * une entrée « à vérifier ». Une seule lecture de la bibliothèque (K8).
 */
class BackfillSeriesMetadataUseCase(
    private val publicationRepository: PublicationRepository,
) {

    data class Outcome(val filled: Int, val overridden: Int, val inferred: Int)

    suspend operator fun invoke(): Outcome {
        val all = publicationRepository.observeAll().first()
        val pending = all.filter { it.seriesDerivedVersion < SeriesNormalizer.DERIVATION_VERSION }
        if (pending.isEmpty()) return Outcome(filled = 0, overridden = 0, inferred = 0)

        // L'inférence a besoin de la bibliothèque entière : elle ne retient un sujet ou un préfixe
        // que s'il apparaît sur plusieurs livres.
        val candidates = pending.filter { !it.seriesManualOverride && it.seriesName.isNullOrBlank() }
        val inferred = SeriesInference.infer(candidates, all)

        var filled = 0
        var overridden = 0
        var inferredCount = 0
        for (publication in pending) {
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
            val guess = if (canonical == null) inferred[publication.id] else null
            publicationRepository.setDerivedSeries(
                id = publication.id,
                normalizedKey = canonical?.normalizedKey ?: guess?.key,
                displayName = canonical?.displayName ?: guess?.displayName,
                status = canonical?.status ?: guess?.let { SeriesStatus.SUSPICIOUS },
                version = SeriesNormalizer.DERIVATION_VERSION,
                extractedIndex = canonical?.index ?: guess?.index,
            )
            filled++
            if (guess != null) inferredCount++
        }
        return Outcome(filled = filled, overridden = overridden, inferred = inferredCount)
    }
}

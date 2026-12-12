package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.CoverImageInspector
import kotlinx.coroutines.flow.first

/**
 * Mesure le format des couvertures enregistrées avant qu'il ne le soit à l'import
 * (colonne ajoutée à NULL par `MIGRATION_64_65`). Idempotent : un livre déjà mesuré, ou
 * sans couverture, n'est pas relu. Une image illisible reste inconnue et sera retentée au
 * prochain passage, au prix d'une lecture d'en-tête.
 */
class BackfillCoverAspectRatiosUseCase(
    private val publicationRepository: PublicationRepository,
    private val coverImageInspector: CoverImageInspector,
) {
    data class Outcome(val measured: Int, val failed: Int)

    suspend operator fun invoke(): Outcome {
        val pending = publicationRepository.observeAll().first()
            .filter { it.coverUri != null && it.coverAspectRatio == null }
        var measured = 0
        for (publication in pending) {
            val ratio = coverImageInspector.aspectRatio(publication.coverUri ?: continue) ?: continue
            publicationRepository.setCoverAspectRatio(publication.id, ratio)
            measured++
        }
        return Outcome(measured = measured, failed = pending.size - measured)
    }
}

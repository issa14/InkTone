package com.inktone.domain.usecase

import com.inktone.domain.model.Publication
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.SeriesAssignment
import com.inktone.domain.service.SeriesNormalizer
import com.inktone.domain.service.SeriesResolver
import kotlinx.coroutines.flow.first

/**
 * Recalcule la série effective de toute la bibliothèque après un import, une suppression ou un
 * changement de règles.
 *
 * Une seule lecture (K8), un calcul pur sur l'ensemble, et seules les lignes dont la forme
 * dérivée change sont écrites. Plus de file « en retard » : un livre importé seul puis rejoint
 * par un second tome est recalculé, et un groupe dont le dernier livre disparaît s'efface.
 *
 * Une surcharge manuelle n'est jamais touchée.
 */
class RecomputeSeriesUseCase(
    private val publicationRepository: PublicationRepository,
) {

    data class Outcome(val scanned: Int, val changed: Int, val series: Int)

    suspend operator fun invoke(): Outcome {
        val all = publicationRepository.observeAll().first()
        if (all.isEmpty()) return Outcome(scanned = 0, changed = 0, series = 0)
        val resolved = SeriesResolver.resolve(all)

        var changed = 0
        for (publication in all) {
            if (publication.seriesManualOverride) continue
            val assignment = resolved[publication.id]
            if (sameDerivedForm(publication, assignment)) continue
            publicationRepository.setDerivedSeries(
                id = publication.id,
                normalizedKey = assignment?.key,
                displayName = assignment?.displayName,
                status = assignment?.status,
                version = SeriesNormalizer.DERIVATION_VERSION,
                source = assignment?.source,
                derivedIndex = assignment?.index,
            )
            changed++
        }
        return Outcome(
            scanned = all.size,
            changed = changed,
            series = resolved.values.map { it.key }.distinct().size,
        )
    }

    private fun sameDerivedForm(publication: Publication, assignment: SeriesAssignment?): Boolean {
        if (assignment == null) {
            return publication.seriesNormalizedKey == null &&
                publication.seriesDisplayName == null &&
                publication.seriesStatus == null &&
                publication.seriesSource == null &&
                publication.seriesDerivedIndex == null &&
                publication.seriesDerivedVersion >= SeriesNormalizer.DERIVATION_VERSION
        }
        return publication.seriesNormalizedKey == assignment.key &&
            publication.seriesDisplayName == assignment.displayName &&
            publication.seriesStatus == assignment.status &&
            publication.seriesSource == assignment.source &&
            publication.seriesDerivedIndex == assignment.index &&
            publication.seriesDerivedVersion >= SeriesNormalizer.DERIVATION_VERSION
    }
}

package com.inktone.domain.usecase

import com.inktone.domain.model.isFinishedAt
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import com.inktone.domain.repository.ReadingStateRepository
import kotlinx.coroutines.flow.first

/**
 * Date les livres déjà terminés avant que la fin de lecture ne soit enregistrée (colonne ajoutée
 * à NULL par `MIGRATION_45_46`). Date retenue : la fin de leur dernière séance, à défaut leur
 * dernière position enregistrée. Écart assumé : un livre terminé puis rouvert prend la date de sa
 * réouverture. Idempotent : sans livre terminé non daté, il ne fait rien.
 *
 * @return le nombre de livres datés.
 */
class BackfillFinishedDatesUseCase(
    private val publicationRepository: PublicationRepository,
    private val readingStateRepository: ReadingStateRepository,
    private val readingSessionRepository: ReadingSessionRepository,
) {
    suspend operator fun invoke(): Int {
        val states = readingStateRepository.getAll().associateBy { it.publicationId }
        val undated = publicationRepository.observeAll().first().filter { publication ->
            publication.finishedAt == null && states[publication.id]?.let { publication.isFinishedAt(it.locator) } == true
        }
        if (undated.isEmpty()) return 0
        // Une requête pour tous les livres, jamais une par livre (K8).
        val lastEnds = readingSessionRepository.getLastSessionEndByPublication()
        undated.forEach { publication ->
            publicationRepository.setFinishedAtIfAbsent(
                publication.id,
                lastEnds[publication.id] ?: states.getValue(publication.id).lastReadAt,
            )
        }
        return undated.size
    }
}

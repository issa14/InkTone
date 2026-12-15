package com.inktone.domain.usecase

import com.inktone.domain.model.Tags
import com.inktone.domain.model.hasTag
import com.inktone.domain.model.withTagRenamed
import com.inktone.domain.repository.PublicationRepository
import kotlinx.coroutines.flow.first

/**
 * Renomme une étiquette sur tous les livres qui la portent. Vers le nom d'une étiquette existante,
 * les deux fusionnent ; une simple correction de casse (« sf » en « SF ») est un renommage.
 */
class RenameTagUseCase(
    private val publicationRepository: PublicationRepository,
) {
    suspend operator fun invoke(from: String, to: String) {
        val name = requireNotNull(Tags.clean(to)) { "le nouveau nom ne peut pas être vide" }
        val updates = publicationRepository.observeAll().first()
            .filter { it.hasTag(from) }
            .mapNotNull { publication ->
                val next = publication.tags.withTagRenamed(from, name)
                if (next == publication.tags) null else publication.id to next
            }
            .toMap()
        if (updates.isNotEmpty()) publicationRepository.setTags(updates, System.currentTimeMillis())
    }
}

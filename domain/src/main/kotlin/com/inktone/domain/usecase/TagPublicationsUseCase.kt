package com.inktone.domain.usecase

import com.inktone.domain.model.Tags
import com.inktone.domain.model.withTag
import com.inktone.domain.model.withoutTag
import com.inktone.domain.repository.PublicationRepository

/**
 * Pose ([tagged] vrai) ou retire une étiquette sur un livre ou une sélection, d'un seul geste.
 * Seuls les livres qui changent sont réécrits et datés : la date arbitre la propagation des
 * étiquettes entre appareils, un livre intact ne doit pas l'emporter à tort.
 */
class TagPublicationsUseCase(
    private val publicationRepository: PublicationRepository,
) {
    suspend operator fun invoke(publicationIds: Collection<String>, tag: String, tagged: Boolean) {
        val name = requireNotNull(Tags.clean(tag)) { "tag ne peut pas être vide" }
        val updates = buildMap {
            publicationIds.forEach { id ->
                val publication = publicationRepository.getById(id) ?: return@forEach
                val next = if (tagged) publication.tags.withTag(name) else publication.tags.withoutTag(name)
                if (next != publication.tags) put(id, next)
            }
        }
        if (updates.isNotEmpty()) publicationRepository.setTags(updates, System.currentTimeMillis())
    }
}

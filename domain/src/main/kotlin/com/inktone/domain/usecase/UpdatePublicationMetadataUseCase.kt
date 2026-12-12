package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository

/**
 * Corrige le titre et les auteurs d'un livre, marqués de l'instant présent : c'est cette date
 * qui arbitre la propagation des métadonnées entre appareils (dernier écrit gagne).
 */
class UpdatePublicationMetadataUseCase(
    private val publicationRepository: PublicationRepository,
) {
    suspend operator fun invoke(publicationId: String, title: String, authors: List<String>) {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotBlank()) { "title ne peut pas être vide" }
        val normalizedAuthors = authors.map { it.trim() }.filter { it.isNotEmpty() }
        publicationRepository.setMetadata(publicationId, trimmedTitle, normalizedAuthors, System.currentTimeMillis())
    }
}

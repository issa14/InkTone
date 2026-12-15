package com.inktone.domain.usecase

import com.inktone.domain.model.hasTag
import com.inktone.domain.model.withoutTag
import com.inktone.domain.repository.PublicationRepository
import kotlinx.coroutines.flow.first

/** Retire une étiquette de tous les livres qui la portent ; les livres restent dans la bibliothèque. */
class DeleteTagUseCase(
    private val publicationRepository: PublicationRepository,
) {
    suspend operator fun invoke(tag: String) {
        val updates = publicationRepository.observeAll().first()
            .filter { it.hasTag(tag) }
            .associate { it.id to it.tags.withoutTag(tag) }
        if (updates.isNotEmpty()) publicationRepository.setTags(updates, System.currentTimeMillis())
    }
}

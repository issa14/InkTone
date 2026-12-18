package com.inktone.domain.usecase

import com.inktone.domain.model.Genre
import com.inktone.domain.model.genres
import com.inktone.domain.repository.PublicationRepository

/**
 * Genres choisis par le lecteur, sur un livre ou une sélection. Le choix part des genres actuels
 * du livre, déduits compris, et les remplace dès qu'il les change. Seuls les livres qui changent
 * sont réécrits et datés : la date arbitre la propagation entre appareils.
 */
class ChooseGenresUseCase(
    private val publicationRepository: PublicationRepository,
) {
    /** Ajoute ([chosen] vrai) ou retire [genre] des genres de chaque livre. */
    suspend fun setGenre(publicationIds: Collection<String>, genre: Genre, chosen: Boolean) {
        val updates = buildMap<String, Set<Genre>?> {
            publicationIds.forEach { id ->
                val publication = publicationRepository.getById(id) ?: return@forEach
                val current = publication.genres
                val next = if (chosen) current + genre else current - genre
                if (next != current) put(id, next)
            }
        }
        if (updates.isNotEmpty()) publicationRepository.setChosenGenres(updates, System.currentTimeMillis())
    }

    /** Rend à chaque livre les genres déduits de ses sujets. */
    suspend fun restoreDeduced(publicationIds: Collection<String>) {
        val updates = buildMap<String, Set<Genre>?> {
            publicationIds.forEach { id ->
                val publication = publicationRepository.getById(id) ?: return@forEach
                if (publication.chosenGenres != null) put(id, null)
            }
        }
        if (updates.isNotEmpty()) publicationRepository.setChosenGenres(updates, System.currentTimeMillis())
    }
}

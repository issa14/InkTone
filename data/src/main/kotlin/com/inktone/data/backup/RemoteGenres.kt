package com.inktone.data.backup

import com.inktone.domain.model.Genre
import com.inktone.domain.repository.PublicationRepository

/**
 * Applique les genres choisis d'une sauvegarde ou d'un autre appareil aux livres où ce choix est
 * plus récent qu'ici (dernier écrit gagne, par livre), comme [applyRemoteTags]. Un choix absent
 * mais daté est un retour aux genres déduits ; un nom de genre inconnu ici est ignoré.
 *
 * @return le nombre de livres dont les genres ont changé.
 */
internal suspend fun applyRemoteGenres(
    payload: BackupPayload,
    matcher: PublicationMatcher,
    publicationRepository: PublicationRepository,
): Int {
    var changed = 0
    payload.publications.forEach { remote ->
        val remoteUpdatedAt = remote.genresUpdatedAt ?: return@forEach
        val localId = matcher.localIdOf(remote.id) ?: return@forEach
        val local = publicationRepository.getById(localId) ?: return@forEach
        val localUpdatedAt = local.genresUpdatedAt
        if (localUpdatedAt == null || remoteUpdatedAt > localUpdatedAt) {
            val genres = remote.chosenGenres?.mapNotNullTo(sortedSetOf()) { name -> Genre.entries.firstOrNull { it.name == name } }
            publicationRepository.setChosenGenres(mapOf(localId to genres), remoteUpdatedAt)
            changed++
        }
    }
    return changed
}

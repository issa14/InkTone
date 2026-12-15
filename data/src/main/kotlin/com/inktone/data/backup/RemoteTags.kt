package com.inktone.data.backup

import com.inktone.domain.repository.PublicationRepository

/**
 * Applique les étiquettes d'une sauvegarde ou d'un autre appareil aux livres dont elles y ont été
 * modifiées plus récemment qu'ici (dernier écrit gagne, par livre). La date distante est gardée
 * telle quelle : c'est elle qui départagera l'appareil d'en face au prochain échange, sans rebond.
 * Une liste vide datée est une décision : toutes les étiquettes du livre ont été retirées.
 *
 * @return le nombre de livres dont les étiquettes ont changé.
 */
internal suspend fun applyRemoteTags(
    payload: BackupPayload,
    matcher: PublicationMatcher,
    publicationRepository: PublicationRepository,
): Int {
    var changed = 0
    payload.publications.forEach { remote ->
        val remoteUpdatedAt = remote.tagsUpdatedAt ?: return@forEach
        val localId = matcher.localIdOf(remote.id) ?: return@forEach
        val local = publicationRepository.getById(localId) ?: return@forEach
        val localUpdatedAt = local.tagsUpdatedAt
        if (localUpdatedAt == null || remoteUpdatedAt > localUpdatedAt) {
            publicationRepository.setTags(mapOf(localId to remote.tags), remoteUpdatedAt)
            changed++
        }
    }
    return changed
}

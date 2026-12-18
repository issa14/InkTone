package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ChosenCoverStore
import com.inktone.domain.service.CoverExtractionResult
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.PublicationParser
import kotlinx.coroutines.flow.first

/**
 * Couverture choisie par le lecteur, et retour à celle du livre. Une couverture choisie survit à
 * la reconstruction des couvertures ([RegenerateCoversUseCase]). Le fichier de la couverture
 * remplacée part avec elle : revenir à celle du livre la ré-extrait.
 */
class ChooseCoverUseCase(
    private val publicationRepository: PublicationRepository,
    private val chosenCoverStore: ChosenCoverStore,
    private val publicationParser: PublicationParser,
    private val fileStorageService: FileStorageService,
) {
    /** Pose l'image [imageUri] comme couverture ; faux si elle est illisible, la couverture restant inchangée. */
    suspend fun choose(publicationId: String, imageUri: String): Boolean {
        val publication = publicationRepository.getById(publicationId) ?: return false
        val stored = chosenCoverStore.store(publicationId, imageUri) ?: return false
        publicationRepository.setCover(publicationId, stored.coverUri, stored.aspectRatio, chosen = true)
        deleteReplaced(publication.id, publication.coverUri)
        return true
    }

    /** Ré-extrait la couverture du fichier ; faux s'il est illisible, la couverture choisie restant en place. */
    suspend fun restore(publicationId: String): Boolean {
        val publication = publicationRepository.getById(publicationId) ?: return false
        val extraction = runCatching { publicationParser.extractCover(publication.fileUri) }.getOrNull()
        if (extraction !is CoverExtractionResult.Success) return false
        publicationRepository.setCover(publicationId, extraction.coverUri, extraction.coverAspectRatio, chosen = false)
        if (publication.coverUri != extraction.coverUri) deleteReplaced(publication.id, publication.coverUri)
        return true
    }

    /** Un fichier de couverture peut, rarement, servir à deux livres (DeletePublicationUseCase) : il reste alors. */
    private suspend fun deleteReplaced(publicationId: String, coverUri: String?) {
        if (coverUri == null) return
        val shared = publicationRepository.observeAll().first().any { it.id != publicationId && it.coverUri == coverUri }
        if (!shared) fileStorageService.deleteOwnedFile(coverUri)
    }
}

package com.inktone.domain.usecase

import com.inktone.domain.model.MetadataQuery
import com.inktone.domain.model.OnlineMetadataLookup
import com.inktone.domain.model.OnlineMetadataSelection
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.OnlineMetadataSource
import com.inktone.domain.service.RemoteImageDownloader
import kotlinx.coroutines.flow.first

/** Cherche en ligne la fiche d'un livre, seulement si le lecteur a activé les métadonnées en ligne (ADR-010). */
class FindOnlineMetadataUseCase(
    private val publicationRepository: PublicationRepository,
    private val preferencesRepository: PreferencesRepository,
    private val source: OnlineMetadataSource,
) {
    suspend operator fun invoke(publicationId: String): OnlineMetadataLookup {
        if (!preferencesRepository.observe().first().onlineMetadataEnabled) return OnlineMetadataLookup.Disabled
        val publication = publicationRepository.getById(publicationId) ?: return OnlineMetadataLookup.NotFound
        if (publication.title.isBlank()) return OnlineMetadataLookup.NotFound
        return source.find(MetadataQuery(publication.title, publication.authors.firstOrNull(), publication.language))
    }
}

/**
 * Pose sur le livre les champs gardés par le lecteur. La couverture devient une couverture
 * choisie : la reconstruction des couvertures la garde.
 */
class ApplyOnlineMetadataUseCase(
    private val publicationRepository: PublicationRepository,
    private val imageDownloader: RemoteImageDownloader,
    private val chooseCover: ChooseCoverUseCase,
) {
    /** Faux si la couverture n'a pas pu être posée ; les autres champs le sont quand même. */
    suspend operator fun invoke(publicationId: String, selection: OnlineMetadataSelection): Boolean {
        if (selection.description != null || selection.subjects != null) {
            publicationRepository.setOnlineMetadata(publicationId, selection.description, selection.subjects)
        }
        val coverUrl = selection.coverUrl ?: return true
        val image = imageDownloader.download(coverUrl) ?: return false
        return try {
            chooseCover.choose(publicationId, image)
        } finally {
            imageDownloader.discard(image)
        }
    }
}

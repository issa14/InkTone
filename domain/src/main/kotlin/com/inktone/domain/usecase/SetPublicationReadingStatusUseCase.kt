package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingStateRepository
import java.time.Clock

class SetPublicationReadingStatusUseCase(
    private val publicationRepository: PublicationRepository,
    private val readingStateRepository: ReadingStateRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    suspend operator fun invoke(publicationId: String, isRead: Boolean) {
        val publication = publicationRepository.getById(publicationId) ?: return
        if (!isRead) {
            readingStateRepository.delete(publicationId)
            publicationRepository.clearFinishedAt(publicationId)
            return
        }
        publicationRepository.setFinishedAtIfAbsent(publicationId, clock.millis())
    }
}

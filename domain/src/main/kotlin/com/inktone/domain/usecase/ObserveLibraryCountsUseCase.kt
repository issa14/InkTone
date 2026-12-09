package com.inktone.domain.usecase

import com.inktone.domain.model.LibraryCounts
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingStateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Inventaire de la bibliothèque, tenu à jour : deux requêtes en tout, jamais une par livre (K8). */
class ObserveLibraryCountsUseCase(
    private val publicationRepository: PublicationRepository,
    private val readingStateRepository: ReadingStateRepository,
) {
    operator fun invoke(): Flow<LibraryCounts> =
        combine(publicationRepository.observeAll(), readingStateRepository.observeAll(), LibraryCounts::of)
            .distinctUntilChanged()
}

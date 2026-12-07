package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.valueobject.ContentLanguage

/**
 * Corrige la langue d'un livre dont les métadonnées l'omettent ou se trompent
 * (Lot Lecture anglaise, palier 1). Seules les langues prises en charge sont
 * proposées : choisir une langue que l'app ne sait pas traiter n'aurait aucun effet.
 */
class ChangePublicationLanguageUseCase(
    private val publicationRepository: PublicationRepository,
) {
    suspend operator fun invoke(publicationId: String, language: ContentLanguage) {
        require(language.isSupported) { "langue non prise en charge : ${language.code}" }
        // Le palier 2 y ajoute la relance de la pré-analyse : le découpage en phrases dépendra de la langue.
        publicationRepository.setLanguage(publicationId, language.code)
    }
}

package com.inktone.domain.usecase

import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.service.PreAnalysisStore
import com.inktone.domain.valueobject.ContentLanguage

/**
 * Corrige la langue d'un livre dont les métadonnées l'omettent ou se trompent
 * (Lot Lecture anglaise). Seules les langues prises en charge sont proposées :
 * choisir une langue que l'app ne sait pas traiter n'aurait aucun effet.
 *
 * Les phrases dépendent de la langue : l'analyse du livre est jetée, et le
 * rafraîchissement de fond le réindexe ([RefreshTextDerivedDataUseCase]). Le texte
 * ne change pas, donc les positions enregistrées restent valables.
 */
class ChangePublicationLanguageUseCase(
    private val publicationRepository: PublicationRepository,
    private val preAnalysisStore: PreAnalysisStore,
    private val chapterParser: ChapterParser,
) {
    suspend operator fun invoke(publicationId: String, language: ContentLanguage) {
        require(language.isSupported) { "langue non prise en charge : ${language.code}" }
        publicationRepository.setLanguage(publicationId, language.code)
        preAnalysisStore.delete(publicationId)
        chapterParser.invalidate(publicationId)
        publicationRepository.setSearchIndexVersion(publicationId, 0)
        publicationRepository.setLocatorAnchorVersion(publicationId, 0)
        publicationRepository.setRefreshFailedFor(publicationId, null)
    }
}

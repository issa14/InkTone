package com.inktone.domain.usecase

import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PreAnalysisBuilder
import com.inktone.domain.service.PreAnalysisStore
import com.inktone.domain.service.PublicationParser

/**
 * Construit la pré-analyse d'un livre qu'on vient d'ouvrir sans elle (cache plafonné, voir
 * [PreAnalysisStore]) : son premier chapitre a été analysé directement, les suivants seront lus
 * dans le cache. Le cache est ensuite ramené sous son plafond.
 *
 * @return vrai si le livre a désormais une pré-analyse à jour.
 */
class PreAnalyzePublicationUseCase(
    private val publicationRepository: PublicationRepository,
    private val publicationParser: PublicationParser,
    private val preAnalysisBuilder: PreAnalysisBuilder,
    private val preAnalysisStore: PreAnalysisStore,
) {
    suspend operator fun invoke(publicationId: String): Boolean {
        val publication = publicationRepository.getById(publicationId) ?: return false
        if (publication.format != PublicationFormat.EPUB) return false
        if (preAnalysisStore.isFresh(publication.id, publication.fileHash)) return true
        // Mêmes chapitres que l'import : page de couverture ajoutée en tête comprise.
        val shells = (publicationParser.parse(publication.fileUri) as? ParseResult.Success)
            ?.documentModel?.chapters ?: return false
        val chapters = preAnalysisBuilder.analyzeAll(publication.fileUri, shells.map { it.href }, publication.contentLanguage)
        preAnalysisStore.save(publication.id, publication.fileHash, chapters)
        preAnalysisBuilder.onPreAnalysisRewritten(publication.id)
        preAnalysisStore.trimToBudget()
        return true
    }
}

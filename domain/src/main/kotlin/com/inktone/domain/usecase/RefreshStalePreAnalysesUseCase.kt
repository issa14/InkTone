package com.inktone.domain.usecase

import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PreAnalysisBuilder
import com.inktone.domain.service.PreAnalysisStore
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.SEARCH_INDEX_VERSION
import com.inktone.domain.service.SearchService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Régénère la pré-analyse (Lot 22) de chaque EPUB dont la pré-analyse est
 * absente ou périmée — voir « Régénération » dans [PreAnalysisStore].
 *
 * Livre par livre, séquentiellement : c'est un travail de fond, qui ne
 * doit pas disputer le processeur à la lecture. Un livre en échec (source
 * déplacée, permission SAF perdue, EPUB malformé) est compté puis ignoré —
 * il ne bloque jamais les suivants.
 *
 * Réindexe aussi la recherche du livre (même source de phrases).
 *
 * Mêmes chapitres que l'import : la liste vient du parsing d'import
 * ([PublicationParser.parse]), seule source qui inclut la page de
 * couverture ajoutée en tête quand l'OPF la sort de l'ordre de lecture.
 *
 * Un livre en échec est marqué pour les versions courantes (parseur, index) et
 * n'est plus retenté avant qu'elles changent : sans cela, un EPUB malformé était
 * réanalysé à chaque démarrage, indéfiniment (lot Stockage allégé, A.2).
 *
 * @param currentParserVersion version du parseur qui produit la pré-analyse.
 */
class RefreshStalePreAnalysesUseCase(
    private val publicationRepository: PublicationRepository,
    private val publicationParser: PublicationParser,
    private val preAnalysisBuilder: PreAnalysisBuilder,
    private val preAnalysisStore: PreAnalysisStore,
    private val searchService: SearchService,
    private val currentParserVersion: Int,
) {

    /** Un livre en échec et sa cause, pour le journal de l'appelant. */
    data class Failure(val title: String, val cause: String)

    data class Outcome(
        val refreshed: Int,
        val alreadyFresh: Int,
        val failed: Int,
        /** Livres sautés car déjà en échec pour ces versions. */
        val skippedAfterFailure: Int = 0,
        val failures: List<Failure> = emptyList(),
    )

    suspend operator fun invoke(): Outcome {
        var refreshed = 0
        var alreadyFresh = 0
        var failed = 0
        var skippedAfterFailure = 0
        val failures = mutableListOf<Failure>()
        val versions = "parser=$currentParserVersion;index=$SEARCH_INDEX_VERSION"
        suspend fun markFailed(publication: Publication, cause: String) {
            failed++
            failures += Failure(publication.title, cause)
            publicationRepository.setRefreshFailedFor(publication.id, versions)
        }
        for (publication in publicationRepository.observeAll().first()) {
            if (publication.format != PublicationFormat.EPUB) continue
            if (publication.searchIndexVersion >= SEARCH_INDEX_VERSION && preAnalysisStore.isFresh(publication.id, publication.fileHash)) {
                alreadyFresh++
                continue
            }
            if (publication.refreshFailedFor == versions) {
                skippedAfterFailure++
                continue
            }
            try {
                val parsed = publicationParser.parse(publication.fileUri)
                val shells = (parsed as? ParseResult.Success)?.documentModel?.chapters
                if (shells == null) {
                    markFailed(publication, "analyse de l'EPUB : $parsed")
                    continue
                }
                val chapters = preAnalysisBuilder.analyzeAll(publication.fileUri, shells.map { it.href })
                preAnalysisStore.save(publication.id, publication.fileHash, chapters)
                // Un parseur qui évolue peut déplacer les offsets des phrases :
                // les longueurs de chapitres (progression) suivent la même
                // analyse que celle que le Lecteur relira.
                // La structure peut avoir changé (page de couverture ajoutée ou retirée,
                // audit UX D1, D4) : le nombre de chapitres suit la même analyse.
                if (chapters.size == shells.size) {
                    publicationRepository.setChapterStructure(publication.id, shells.size, ChapterLengths.of(chapters))
                } else if (chapters.size == publication.chapterCount) {
                    publicationRepository.setChapterLengths(publication.id, ChapterLengths.of(chapters))
                }
                // L'index de recherche est adressé par les mêmes offsets : il suit la
                // pré-analyse, sans quoi un parseur ou un tokeniseur qui change le laisse
                // dans l'ancien espace (audit UX D8, D17).
                searchService.deletePublication(publication.id)
                chapters.forEachIndexed { position, chapter ->
                    searchService.indexSentences(publication.id, position, chapter.href, chapter.sentences)
                }
                // Posé seulement une fois tous les chapitres indexés : un index interrompu ou partiel
                // reste à refaire à la passe suivante (audit UX D11).
                if (chapters.size == shells.size) publicationRepository.setSearchIndexVersion(publication.id, SEARCH_INDEX_VERSION)
                preAnalysisBuilder.onPreAnalysisRewritten(publication.id)
                if (publication.refreshFailedFor != null) publicationRepository.setRefreshFailedFor(publication.id, null)
                refreshed++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                markFailed(publication, e.toString())
            }
        }
        return Outcome(
            refreshed = refreshed,
            alreadyFresh = alreadyFresh,
            failed = failed,
            skippedAfterFailure = skippedAfterFailure,
            failures = failures,
        )
    }
}

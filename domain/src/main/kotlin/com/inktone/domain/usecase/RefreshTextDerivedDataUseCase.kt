package com.inktone.domain.usecase

import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.plainText
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.PDF_TEXT_VERSION
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PreAnalysisBuilder
import com.inktone.domain.service.PreAnalysisStore
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.SEARCH_INDEX_VERSION
import com.inktone.domain.service.SearchService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Remet à jour, pour chaque EPUB ou PDF en retard sur les versions courantes, ce qui
 * dérive de l'analyse de son texte : index de recherche, longueurs de chapitres
 * et ancrage des positions (ADR-027). Un livre est en retard si son index
 * ([SEARCH_INDEX_VERSION]) ou l'ancrage de ses positions ([currentParserVersion])
 * est d'une version antérieure, ou s'il n'a pas de longueurs de chapitres.
 *
 * Tout est fait **en mémoire**, en une passe par livre : la pré-analyse n'est
 * persistée que pour un livre déjà ouvert, qui en avait une (cache plafonné,
 * voir [PreAnalysisStore]). Le ré-ancrage se fait dans la même passe, sur le
 * texte qui vient d'être analysé : il ne dépend plus de la présence d'une
 * pré-analyse sur disque, que la plupart des livres n'ont plus.
 *
 * Un PDF a sa propre version de texte ([PDF_TEXT_VERSION]) et ni longueurs, ni sommaire, ni
 * pré-analyse : ses chapitres sont ses pages.
 *
 * Livre par livre, séquentiellement : c'est un travail de fond, qui ne
 * doit pas disputer le processeur à la lecture. Mêmes chapitres que l'import :
 * la liste vient du parsing d'import ([PublicationParser.parse]), qui inclut la
 * page de couverture ajoutée en tête quand l'OPF la sort de l'ordre de lecture.
 *
 * Un livre en échec est marqué pour les versions courantes (parseur, index) et
 * n'est plus retenté avant qu'elles changent : sans cela, un EPUB malformé était
 * réanalysé à chaque démarrage, indéfiniment (lot Stockage allégé, A.2).
 *
 * @param currentParserVersion version du parseur qui produit l'analyse.
 */
class RefreshTextDerivedDataUseCase(
    private val publicationRepository: PublicationRepository,
    private val publicationParser: PublicationParser,
    private val preAnalysisBuilder: PreAnalysisBuilder,
    private val preAnalysisStore: PreAnalysisStore,
    private val searchService: SearchService,
    private val reanchorer: PublicationLocatorReanchorer,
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
        /** Positions recalées dans un texte qui avait changé, et celles qui n'ont pas pu l'être. */
        val reanchored: Int = 0,
        val notReanchored: Int = 0,
    )

    suspend operator fun invoke(): Outcome {
        var refreshed = 0
        var alreadyFresh = 0
        var failed = 0
        var skippedAfterFailure = 0
        var reanchored = 0
        var notReanchored = 0
        val failures = mutableListOf<Failure>()
        suspend fun markFailed(publication: Publication, cause: String) {
            failed++
            failures += Failure(publication.title, cause)
            publicationRepository.setRefreshFailedFor(publication.id, versionsFor(publication.format))
        }
        for (publication in publicationRepository.observeAll().first()) {
            if (publication.format == PublicationFormat.TXT || publication.format == PublicationFormat.CBZ) continue
            val isPdf = publication.format == PublicationFormat.PDF
            val textVersion = if (isPdf) PDF_TEXT_VERSION else currentParserVersion
            val versions = versionsFor(publication.format)
            val upToDate = publication.searchIndexVersion >= SEARCH_INDEX_VERSION &&
                publication.locatorAnchorVersion >= textVersion &&
                (isPdf || publication.chapterLengths != null)
            if (upToDate) {
                alreadyFresh++
                continue
            }
            if (publication.refreshFailedFor == versions) {
                skippedAfterFailure++
                continue
            }
            try {
                // `parse` réécrit aussi la couverture, sans intérêt pour un PDF : sa structure est son nombre de pages.
                val parsed = if (isPdf) publicationParser.openForReading(publication) else publicationParser.parse(publication.fileUri)
                val shells = (parsed as? ParseResult.Success)?.documentModel?.chapters
                if (shells == null) {
                    markFailed(publication, "analyse du livre : $parsed")
                    continue
                }
                val analyzed = preAnalysisBuilder.analyzeAll(publication.fileUri, shells.map { it.href }, publication.contentLanguage)
                // La structure peut avoir changé (page de couverture ajoutée ou retirée,
                // audit UX D1, D4) : le nombre de chapitres suit la même analyse.
                if (!isPdf && analyzed.size == shells.size) {
                    publicationRepository.setChapterStructure(publication.id, shells.size, ChapterLengths.of(analyzed))
                    // Le sommaire suit la même structure : ses index et ses ancres sont ceux de cette analyse.
                    publicationRepository.setChapterHeadings(
                        publication.id,
                        ChapterHeadings.of((parsed as ParseResult.Success).documentModel.tableOfContents, analyzed),
                    )
                } else if (!isPdf && analyzed.size == publication.chapterCount) {
                    publicationRepository.setChapterLengths(publication.id, ChapterLengths.of(analyzed))
                }
                // L'index de recherche est adressé par les mêmes offsets : il suit l'analyse,
                // sans quoi un parseur ou un tokeniseur qui change le laisse dans l'ancien
                // espace (audit UX D8, D17).
                searchService.deletePublication(publication.id)
                analyzed.forEachIndexed { position, chapter ->
                    searchService.indexSentences(publication.id, position, chapter.href, chapter.sentences)
                }
                // Ancrage sur le texte qui vient d'être analysé. Le rang est celui de l'ordre
                // de lecture du Lecteur, couverture ajoutée comprise (audit UX D2).
                val byHref = analyzed.withIndex().associate { (position, chapter) -> chapter.href to (position to chapter.plainText()) }
                val anchoring = reanchorer.reanchor(publication.id) { href -> byHref[href] }
                reanchored += anchoring.reanchored
                notReanchored += anchoring.notReanchored
                publicationRepository.setLocatorAnchorVersion(publication.id, textVersion)
                // Posé seulement une fois tous les chapitres indexés : un index interrompu ou partiel
                // reste à refaire à la passe suivante (audit UX D11).
                if (analyzed.size == shells.size) publicationRepository.setSearchIndexVersion(publication.id, SEARCH_INDEX_VERSION)
                // Livre déjà ouvert : sa pré-analyse périmée est remplacée, l'analyse est en main.
                if (!isPdf && preAnalysisStore.exists(publication.id)) {
                    preAnalysisStore.save(publication.id, publication.fileHash, analyzed)
                    preAnalysisBuilder.onPreAnalysisRewritten(publication.id)
                }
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
            reanchored = reanchored,
            notReanchored = notReanchored,
        )
    }

    private fun versionsFor(format: PublicationFormat): String =
        if (format == PublicationFormat.PDF) "pdf=$PDF_TEXT_VERSION;index=$SEARCH_INDEX_VERSION"
        else "parser=$currentParserVersion;index=$SEARCH_INDEX_VERSION"
}

package com.inktone.domain.service

import kotlinx.coroutines.flow.Flow

import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Sentence
import com.inktone.domain.valueobject.Locator

/**
 * Version de l'index plein texte (tokeniseur, contenu indexé). Un livre dont `searchIndexVersion` est
 * plus petite est réindexé en tâche de fond (audit UX D8, D11).
 */
const val SEARCH_INDEX_VERSION = 1

/**
 * Version du texte extrait d'une page PDF. Un PDF dont `locatorAnchorVersion` est plus petite est
 * réindexé et ses positions ré-ancrées (ADR-027). Distincte de celle du parseur EPUB : changer l'une
 * ne fait pas réanalyser les livres de l'autre format.
 * 1 : paragraphes reconstitués, mots coupés recollés, numéros de page retirés.
 * 2 : tiret gardé devant un pronom coupé en fin de ligne (« pensez-vous »).
 * 3 : phrases découpées dans la langue du livre (Lot Lecture anglaise), texte inchangé.
 */
const val PDF_TEXT_VERSION = 3

/** Contrat implémenté par la recherche FTS (Blueprint §6.9, Phase 7). */
interface SearchService {
    suspend fun search(query: String, publicationId: String? = null): List<SearchResult>

    /**
     * Avancement (0 à 1) de la reconstruction de l'index après un changement de sa structure ;
     * `null` quand aucune n'est en cours. Tant qu'elle dure, la recherche ne couvre qu'une
     * partie de la bibliothèque : l'interface doit le dire.
     */
    val indexRebuildProgress: Flow<Float?>

    /**
     * Fait avancer cette reconstruction tant que [shouldContinue] le permet (travail de fond).
     *
     * @return vrai quand elle est terminée ou qu'il n'y en a pas, faux s'il reste du travail.
     */
    suspend fun continueIndexRebuild(shouldContinue: () -> Boolean): Boolean

    /** Retire de l'index toutes les phrases d'une publication (sa suppression). */
    suspend fun deletePublication(publicationId: String)

    /**
     * Peuple l'index à partir d'un [DocumentModel] déjà extrait (Tâche
     * 7.3.2 — à l'import, pas de second passage de parsing). Appelé par
     * [com.inktone.domain.usecase.ImportPublicationUseCase] après
     * insertion de la publication.
     */
    suspend fun indexPublication(publicationId: String, documentModel: DocumentModel)

    /**
     * Peuple l'index à partir des [Sentence] extraites d'un [ChapterContent.Rich]
     * (Plan v3, Palier 2.4). L'indexation FTS est identique — elle indexe
     * [Sentence.text]. L'appelant fournit les sentences + le href de la
     * ressource (pour reconstruire le [Locator]).
     */
    suspend fun indexSentences(
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
        sentences: List<Sentence>,
    )
}

/**
 * Phrase trouvée, à sa position. [contextBefore] et [contextAfter] sont la fin de la phrase
 * précédente et le début de la suivante dans le même chapitre, coupés à un mot ([SearchContext]),
 * vides en bord de chapitre : ils départagent deux occurrences d'une même phrase. Affichage
 * seulement, jamais une ancre de position, que porte [Locator.text].
 */
data class SearchResult(
    val publicationId: String,
    val locator: Locator,
    val snippet: String,
    val contextBefore: String = "",
    val contextAfter: String = "",
)

/**
 * Coupe le contexte d'un résultat de recherche à une longueur lisible, sur une frontière de mot ;
 * une coupe est marquée d'une ellipse, qui n'entre pas dans [MAX_LENGTH].
 */
object SearchContext {
    const val MAX_LENGTH = 60
    private const val ELLIPSIS = "…"

    /** Fin de [text], au plus [MAX_LENGTH] caractères, sans mot entamé en tête. */
    fun tail(text: String): String {
        val trimmed = text.trim()
        if (trimmed.length <= MAX_LENGTH) return trimmed
        val cut = trimmed.substring(trimmed.length - MAX_LENGTH)
        val firstSpace = cut.indexOf(' ')
        return ELLIPSIS + if (firstSpace < 0) cut else cut.substring(firstSpace + 1).trimStart()
    }

    /** Début de [text], au plus [MAX_LENGTH] caractères, sans mot entamé en fin. */
    fun head(text: String): String {
        val trimmed = text.trim()
        if (trimmed.length <= MAX_LENGTH) return trimmed
        val cut = trimmed.substring(0, MAX_LENGTH)
        val lastSpace = cut.lastIndexOf(' ')
        return (if (lastSpace < 0) cut else cut.substring(0, lastSpace).trimEnd()) + ELLIPSIS
    }
}

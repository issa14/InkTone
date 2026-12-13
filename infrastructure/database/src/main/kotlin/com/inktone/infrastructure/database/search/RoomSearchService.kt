package com.inktone.infrastructure.database.search

import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import com.inktone.infrastructure.database.SearchIndexRebuilder
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Sentence
import com.inktone.domain.service.SearchContext
import com.inktone.domain.service.SearchResult
import com.inktone.domain.service.SearchService
import com.inktone.domain.valueobject.Locator
import com.inktone.infrastructure.database.dao.SentenceFtsDao
import com.inktone.infrastructure.database.dao.SentenceHit
import com.inktone.infrastructure.database.entity.SentenceFtsEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémente [SearchService] via FTS4 (Tâche 7.3.3).
 *
 * Échappement (Tâche 7.3.3, point d'attention explicite du plan) :
 * toute la requête utilisateur est enveloppée dans une phrase FTS4 entre
 * guillemets (`"..."`, avec les guillemets internes doublés) — à
 * l'intérieur d'une phrase, FTS4 traite `*`, `-`, `NEAR`, `AND`, `OR`
 * comme du texte littéral plutôt que comme des opérateurs. Choix délibéré
 * plutôt qu'un filtrage caractère par caractère : plus simple, et le
 * comportement recherché ici est « cette suite de mots », pas un langage
 * de requête exposé à l'utilisateur.
 */
@Singleton
class RoomSearchService @Inject constructor(
    private val sentenceFtsDao: SentenceFtsDao,
    private val rebuilder: SearchIndexRebuilder,
) : SearchService {

    override val indexRebuildProgress: Flow<Float?> = rebuilder.progress
        .onStart { withContext(Dispatchers.IO) { rebuilder.refreshProgress() } }

    override suspend fun continueIndexRebuild(shouldContinue: () -> Boolean): Boolean =
        withContext(Dispatchers.IO) { rebuilder.continueRebuild(shouldContinue) }

    /** Pendant une reconstruction, les anciennes lignes d'un livre réindexé ne doivent plus être recopiées. */
    private suspend fun markReindexed(publicationId: String) =
        withContext(Dispatchers.IO) { rebuilder.markReindexed(publicationId) }

    override suspend fun search(query: String, publicationId: String?): List<SearchResult> {
        val sanitized = sanitizeFtsQuery(query)
        if (sanitized.isBlank()) return emptyList()

        val rows = if (publicationId != null) {
            sentenceFtsDao.searchInPublication(sanitized, publicationId, MAX_RESULTS)
        } else {
            sentenceFtsDao.searchAll(sanitized, MAX_RESULTS)
        }
        return rows.map { it.toSearchResult() }
    }

    override suspend fun deletePublication(publicationId: String) {
        markReindexed(publicationId)
        sentenceFtsDao.deleteForPublication(publicationId)
    }

    override suspend fun indexPublication(publicationId: String, documentModel: DocumentModel) {
        markReindexed(publicationId)
        val entities = documentModel.chapters.flatMap { chapter ->
            chapter.sentences.map { sentence ->
                SentenceFtsEntity(
                    publicationId = publicationId,
                    chapterIndex = chapter.index,
                    resourceHref = chapter.href,
                    charOffset = sentence.startOffset,
                    text = sentence.text,
                )
            }
        }
        if (entities.isNotEmpty()) sentenceFtsDao.insertAll(entities)
    }

    override suspend fun indexSentences(
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
        sentences: List<Sentence>,
    ) {
        markReindexed(publicationId)
        val entities = sentences.map { sentence ->
            SentenceFtsEntity(
                publicationId = publicationId,
                chapterIndex = chapterIndex,
                resourceHref = resourceHref,
                charOffset = sentence.startOffset,
                text = sentence.text,
            )
        }
        if (entities.isNotEmpty()) sentenceFtsDao.insertAll(entities)
    }

    /**
     * Le dernier mot est cherché comme début de mot (`*` en fin de phrase
     * FTS4) : « recher » trouve « recherche » pendant la frappe, au lieu de
     * ne rien afficher tant que le mot n'est pas complet. Les mots qui
     * précèdent restent exacts.
     */
    private fun sanitizeFtsQuery(query: String): String {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return ""
        return "\"${trimmed.replace("\"", "\"\"")}*\""
    }

    private companion object {
        /** Borne d'affichage : au-delà, la requête doit être précisée. */
        const val MAX_RESULTS = 200
    }

    private fun SentenceHit.toSearchResult() = SearchResult(
        publicationId = publicationId,
        locator = Locator(resourceHref = resourceHref, chapterIndex = chapterIndex, charOffset = charOffset),
        snippet = text,
        contextBefore = previousText?.let(SearchContext::tail).orEmpty(),
        contextAfter = nextText?.let(SearchContext::head).orEmpty(),
    )
}

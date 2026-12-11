package com.inktone.core.testing.fake

import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Sentence
import com.inktone.domain.service.SearchResult
import com.inktone.domain.service.SearchService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSearchService : SearchService {
    val indexedDocuments = mutableMapOf<String, DocumentModel>()
    val indexedDocumentCalls = mutableListOf<String>()
    var indexPublicationFailure: Exception? = null

    /** Chapitres indexés phrase par phrase : (index de chapitre, href), dans l'ordre d'appel. */
    val indexedChapters = mutableListOf<Pair<Int, String>>()
    var nextSearchResult: List<SearchResult> = emptyList()

    /** Livre demandé à chaque recherche (`null` = toute la bibliothèque), dans l'ordre. */
    val searchedPublicationIds = mutableListOf<String?>()

    /** Avancement simulé de la reconstruction de l'index, réglable par le test. */
    val rebuildProgress = MutableStateFlow<Float?>(null)
    override val indexRebuildProgress: Flow<Float?> = rebuildProgress

    override suspend fun continueIndexRebuild(shouldContinue: () -> Boolean): Boolean {
        rebuildProgress.value = null
        return true
    }

    override suspend fun search(query: String, publicationId: String?): List<SearchResult> {
        searchedPublicationIds += publicationId
        return nextSearchResult
    }

    /** Publications retirées de l'index, dans l'ordre. */
    val deletedPublications = mutableListOf<String>()

    override suspend fun deletePublication(publicationId: String) {
        deletedPublications += publicationId
    }

    override suspend fun indexPublication(publicationId: String, documentModel: DocumentModel) {
        indexedDocumentCalls += publicationId
        indexPublicationFailure?.let { throw it }
        indexedDocuments[publicationId] = documentModel
    }

    override suspend fun indexSentences(
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
        sentences: List<Sentence>,
    ) {
        indexedChapters += chapterIndex to resourceHref
    }
}

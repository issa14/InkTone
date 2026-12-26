package com.inktone.domain.repository

import com.inktone.domain.model.VocabularyReview
import com.inktone.domain.model.VocabularyWord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Mots retenus, un par mot-vedette. */
interface VocabularyRepository {
    /** Du plus récemment cherché au plus ancien. */
    fun observe(): Flow<List<VocabularyWord>>

    /** Un mot déjà retenu prend la date et la phrase de sa dernière recherche. */
    suspend fun remember(word: VocabularyWord)

    suspend fun setReview(headword: String, review: VocabularyReview)

    suspend fun delete(headword: String)
}

object EmptyVocabularyRepository : VocabularyRepository {
    override fun observe(): Flow<List<VocabularyWord>> = flowOf(emptyList())
    override suspend fun remember(word: VocabularyWord) = Unit
    override suspend fun setReview(headword: String, review: VocabularyReview) = Unit
    override suspend fun delete(headword: String) = Unit
}

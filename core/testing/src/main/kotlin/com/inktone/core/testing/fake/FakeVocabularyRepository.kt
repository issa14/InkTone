package com.inktone.core.testing.fake

import com.inktone.domain.model.VocabularyReview
import com.inktone.domain.model.VocabularyWord
import com.inktone.domain.repository.VocabularyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeVocabularyRepository : VocabularyRepository {
    private val words = MutableStateFlow(emptyMap<String, VocabularyWord>())

    override fun observe(): Flow<List<VocabularyWord>> = words.map { all -> all.values.sortedByDescending { it.lookedUpAt } }

    override suspend fun remember(word: VocabularyWord) = words.update { it + (word.headword to word) }

    override suspend fun setReview(headword: String, review: VocabularyReview) =
        words.update { all -> all[headword]?.let { all + (headword to it.copy(review = review)) } ?: all }

    override suspend fun delete(headword: String) = words.update { it - headword }
}

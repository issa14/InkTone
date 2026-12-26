package com.inktone.data.repository

import com.inktone.domain.model.VocabularyReview
import com.inktone.domain.model.VocabularyWord
import com.inktone.domain.repository.VocabularyRepository
import com.inktone.domain.valueobject.Locator
import com.inktone.infrastructure.database.dao.VocabularyDao
import com.inktone.infrastructure.database.entity.VocabularyWordEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomVocabularyRepository @Inject constructor(
    private val dao: VocabularyDao,
) : VocabularyRepository {
    override fun observe(): Flow<List<VocabularyWord>> = dao.observeAll().map { words -> words.map { it.toDomain() } }
    override suspend fun remember(word: VocabularyWord) = dao.upsert(word.toEntity())
    override suspend fun setReview(headword: String, review: VocabularyReview) = dao.setReview(headword, review.streak, review.nextAt)
    override suspend fun delete(headword: String) = dao.delete(headword)
}

private fun VocabularyWordEntity.toDomain(): VocabularyWord {
    val href = resourceHref
    val chapter = chapterIndex
    return VocabularyWord(
        headword = headword,
        definition = definition,
        sentence = sentence,
        bookTitle = bookTitle,
        publicationId = publicationId,
        locator = if (href != null && chapter != null) Locator(resourceHref = href, chapterIndex = chapter, charOffset = charOffset ?: 0) else null,
        lookedUpAt = lookedUpAt,
        review = VocabularyReview(streak = reviewStreak, nextAt = nextReviewAt),
    )
}

private fun VocabularyWord.toEntity() = VocabularyWordEntity(
    headword = headword,
    definition = definition,
    sentence = sentence,
    bookTitle = bookTitle,
    publicationId = publicationId,
    resourceHref = locator?.resourceHref,
    chapterIndex = locator?.chapterIndex,
    charOffset = locator?.charOffset,
    lookedUpAt = lookedUpAt,
    reviewStreak = review.streak,
    nextReviewAt = review.nextAt,
)

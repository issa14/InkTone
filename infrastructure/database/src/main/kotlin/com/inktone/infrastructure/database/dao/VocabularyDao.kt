package com.inktone.infrastructure.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.inktone.infrastructure.database.entity.VocabularyWordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VocabularyDao {
    // Le livre a pu être supprimé depuis : sans lui, le mot n'a plus d'endroit où retourner.
    @Query(
        """
        SELECT w.headword, w.definition, w.sentence, w.bookTitle, p.id AS publicationId,
               w.resourceHref, w.chapterIndex, w.charOffset, w.lookedUpAt, w.reviewStreak, w.nextReviewAt
        FROM vocabulary_words w LEFT JOIN publications p ON p.id = w.publicationId
        ORDER BY w.lookedUpAt DESC
        """,
    )
    fun observeAll(): Flow<List<VocabularyWordEntity>>

    @Upsert
    suspend fun upsert(word: VocabularyWordEntity)

    @Query("UPDATE vocabulary_words SET reviewStreak = :streak, nextReviewAt = :nextAt WHERE headword = :headword")
    suspend fun setReview(headword: String, streak: Int, nextAt: Long)

    @Query("DELETE FROM vocabulary_words WHERE headword = :headword")
    suspend fun delete(headword: String)
}

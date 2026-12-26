package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabularyReviewTest {

    private val day = 24 * 60 * 60 * 1000L

    private fun word(headword: String, review: VocabularyReview = VocabularyReview(), definition: String = "sens") =
        VocabularyWord(headword, definition, null, null, null, null, lookedUpAt = 0L, review = review)

    @Test
    fun `un mot su attend de plus en plus longtemps, un mot oublie repart du debut`() {
        var review = VocabularyReview()
        val waits = (1..8).map {
            review = review.answered(remembered = true, now = 0L)
            (review.nextAt + day / 2) / day
        }
        assertEquals(listOf(2L, 4L, 8L, 16L, 35L, 90L, 90L, 90L), waits)

        review = review.answered(remembered = false, now = 0L)
        assertEquals(0, review.streak)
        assertTrue("un mot vu le soir revient le lendemain matin", review.isDue(day / 2))
        assertFalse(review.isDue(day / 2 - 1))
    }

    @Test
    fun `les mots en retard passent d'abord, ceux sans definition jamais`() {
        val words = listOf(word("demain", VocabularyReview(1, 200)), word("tard", VocabularyReview(1, 90)), word("vide", definition = ""), word("neuf"))
        assertEquals(listOf("neuf", "tard"), words.dueForReview(now = 100).map { it.headword })
    }
}

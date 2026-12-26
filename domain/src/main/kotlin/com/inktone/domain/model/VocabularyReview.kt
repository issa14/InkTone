package com.inktone.domain.model

/**
 * Rappels espacés d'un mot : chaque fois qu'il revient à l'esprit, il attend plus longtemps avant
 * d'être redemandé ; oublié, il repart du début.
 */
data class VocabularyReview(
    /** Rappels réussis d'affilée. */
    val streak: Int = 0,
    /** Instant à partir duquel redemander le mot ; 0 pour un mot jamais révisé. */
    val nextAt: Long = 0L,
) {
    init {
        require(streak >= 0) { "streak ne peut pas être négatif" }
    }

    fun isDue(now: Long): Boolean = nextAt <= now

    fun answered(remembered: Boolean, now: Long): VocabularyReview =
        if (remembered) {
            VocabularyReview(streak + 1, now + INTERVAL_DAYS[streak.coerceAtMost(INTERVAL_DAYS.lastIndex)] * DAY_MS - EARLY_MS)
        } else {
            VocabularyReview(0, now + DAY_MS - EARLY_MS)
        }

    private companion object {
        val INTERVAL_DAYS = intArrayOf(2, 4, 8, 16, 35, 90)
        const val DAY_MS = 24 * 60 * 60 * 1000L

        /** Un mot vu le soir se redemande dès le lendemain matin. */
        const val EARLY_MS = DAY_MS / 2
    }
}

/** Mots à réviser maintenant, les plus en retard d'abord ; un mot sans définition n'a rien à rappeler. */
fun List<VocabularyWord>.dueForReview(now: Long): List<VocabularyWord> =
    filter { it.definition.isNotBlank() && it.review.isDue(now) }.sortedWith(compareBy({ it.review.nextAt }, { it.lookedUpAt }))

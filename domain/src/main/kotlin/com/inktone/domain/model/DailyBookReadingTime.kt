package com.inktone.domain.model

/** Temps passé sur un livre (lecture et écoute) un jour donné, [date] au format ISO « AAAA-MM-JJ », heure locale. */
data class DailyBookReadingTime(
    val date: String,
    val publicationId: String,
    val durationMs: Long,
) {
    init {
        require(publicationId.isNotBlank()) { "publicationId ne peut pas être vide" }
        require(durationMs >= 0) { "durationMs ne peut pas être négatif" }
    }
}

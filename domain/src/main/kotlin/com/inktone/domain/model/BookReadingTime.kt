package com.inktone.domain.model

/** Temps passé sur un livre (lecture et écoute) dans une période, agrégé par la base. */
data class BookReadingTime(
    val publicationId: String,
    val durationMs: Long,
) {
    init {
        require(publicationId.isNotBlank()) { "publicationId ne peut pas être vide" }
        require(durationMs >= 0) { "durationMs ne peut pas être négatif" }
    }
}

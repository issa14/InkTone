package com.inktone.infrastructure.database.projection

/** Projection Room du temps passé sur un livre dans une période (lecture et écoute). */
data class BookDurationProjection(
    val publicationId: String,
    val durationMs: Long,
)

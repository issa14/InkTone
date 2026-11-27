package com.inktone.infrastructure.database.projection

/** Projection Room du temps passé sur un livre un jour donné (date ISO, heure locale). */
data class DailyBookDurationProjection(
    val date: String,
    val publicationId: String,
    val durationMs: Long,
)

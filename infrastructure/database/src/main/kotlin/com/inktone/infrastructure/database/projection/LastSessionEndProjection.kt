package com.inktone.infrastructure.database.projection

/** Projection Room : fin de la dernière séance d'un livre. */
data class LastSessionEndProjection(
    val publicationId: String,
    val lastEndedAt: Long,
)

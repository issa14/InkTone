package com.inktone.domain.model

/** Nature de l'élément supprimé que désigne une [SyncTombstone]. */
enum class TombstoneKind { BOOKMARK, ANNOTATION, FREE_NOTE }

/**
 * Trace de la suppression d'un signet, d'une annotation ou d'une note libre, transportée par la synchronisation pour
 * que les autres appareils la répliquent et que l'élément ne revienne pas (audit UX D61).
 */
data class SyncTombstone(
    val id: String,
    val kind: TombstoneKind,
    val deletedAt: Long,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
    }
}

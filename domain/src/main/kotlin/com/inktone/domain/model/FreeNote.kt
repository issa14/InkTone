package com.inktone.domain.model

import com.inktone.domain.valueobject.Locator

/**
 * Note libre indépendante ou rattachée à un ouvrage ; les passages cités
 * conservent leurs propres [FreeNoteCitation.locator] sans ancrer le texte
 * libre entier à une position. Permet de prendre des notes de lecture
 * transversales, des fiches ou des réflexions rapides depuis l'onglet Notes.
 */
data class FreeNote(
    val id: String,
    val title: String? = null,
    val content: String = "",
    val publicationId: String? = null,
    val citations: List<FreeNoteCitation> = emptyList(),
    val color: AnnotationColor? = null,
    val isPinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
    }
}

/** Passage cité dans une note libre, indépendant de la durée de vie de son annotation source. */
data class FreeNoteCitation(
    val id: String,
    val annotationId: String,
    val publicationId: String,
    val publicationTitle: String?,
    val excerpt: String,
    val locator: Locator,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
        require(annotationId.isNotBlank()) { "annotationId ne peut pas être vide" }
        require(publicationId.isNotBlank()) { "publicationId ne peut pas être vide" }
        require(excerpt.isNotBlank()) { "excerpt ne peut pas être vide" }
    }
}

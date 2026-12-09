package com.inktone.domain.model

/**
 * Note libre indépendante ou rattachée à un ouvrage sans ancrage sur un
 * passage précis ([Locator]). Permet de prendre des notes de lecture
 * transversales, des fiches ou des réflexions rapides depuis l'onglet Notes.
 */
data class FreeNote(
    val id: String,
    val title: String? = null,
    val content: String = "",
    val publicationId: String? = null,
    val color: AnnotationColor? = null,
    val isPinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
    }
}

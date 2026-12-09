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
    /**
     * Titre effectif pour l'affichage en liste : le titre explicite s'il est
     * renseigné, sinon la première ligne non vide du contenu (façon Apple Notes).
     */
    fun displayTitle(): String =
        title?.trim()?.takeIf { it.isNotEmpty() }
            ?: content.lineSequence().map { it.trim().removePrefix("#").trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
}

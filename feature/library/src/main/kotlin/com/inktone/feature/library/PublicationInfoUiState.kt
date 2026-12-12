package com.inktone.feature.library

/** Écran « Infos du livre » : correction du titre et des auteurs, un auteur par ligne. */
data class PublicationInfoUiState(
    val publicationId: String? = null,
    val isLoading: Boolean = true,
    /** Livre introuvable (supprimé entre l'ouverture et le chargement) : l'écran se ferme. */
    val missing: Boolean = false,
    val title: String = "",
    val authorsText: String = "",
) {
    val canSave: Boolean get() = !isLoading && !missing && title.isNotBlank()
}

sealed interface PublicationInfoIntent {
    data class Load(val publicationId: String) : PublicationInfoIntent
    data class SetTitle(val title: String) : PublicationInfoIntent
    data class SetAuthors(val authors: String) : PublicationInfoIntent
    data object Save : PublicationInfoIntent
}

sealed interface PublicationInfoEffect {
    data object Saved : PublicationInfoEffect
    data object Missing : PublicationInfoEffect
}

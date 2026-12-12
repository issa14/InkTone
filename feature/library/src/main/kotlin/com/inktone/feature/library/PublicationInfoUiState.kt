package com.inktone.feature.library

import com.inktone.domain.valueobject.ContentLanguage

/** Écran « Infos du livre » : correction du titre, des auteurs (un par ligne) et de la langue. */
data class PublicationInfoUiState(
    val publicationId: String? = null,
    val isLoading: Boolean = true,
    /** Livre introuvable (supprimé entre l'ouverture et le chargement) : l'écran se ferme. */
    val missing: Boolean = false,
    val title: String = "",
    val authorsText: String = "",
    /** Langue dans laquelle le livre est traité ([com.inktone.domain.model.Publication.contentLanguage]). */
    val language: ContentLanguage = ContentLanguage.FRENCH,
    /** Langue au chargement : seul un choix différent réécrit la langue (et relance l'analyse). */
    val loadedLanguage: ContentLanguage = ContentLanguage.FRENCH,
) {
    val canSave: Boolean get() = !isLoading && !missing && title.isNotBlank()
}

sealed interface PublicationInfoIntent {
    data class Load(val publicationId: String) : PublicationInfoIntent
    data class SetTitle(val title: String) : PublicationInfoIntent
    data class SetAuthors(val authors: String) : PublicationInfoIntent
    data class SetLanguage(val language: ContentLanguage) : PublicationInfoIntent
    data object Save : PublicationInfoIntent
}

sealed interface PublicationInfoEffect {
    data object Saved : PublicationInfoEffect
    data object Missing : PublicationInfoEffect
}

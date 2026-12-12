package com.inktone.feature.library

/** Écran « Infos du livre » : correction du titre et des auteurs, un auteur par ligne. */
data class PublicationInfoUiState(
    val publicationId: String? = null,
    val isLoading: Boolean = true,
    /** Livre introuvable (supprimé entre l'ouverture et le chargement) : l'écran se ferme. */
    val missing: Boolean = false,
    val title: String = "",
    val authorsText: String = "",
    /** Série saisie à la main ; vide = le livre n'appartient à aucune série. */
    val seriesName: String = "",
    /** Tome, en texte libre pour accepter « 1,5 » ; vide = pas de tome. */
    val seriesIndexText: String = "",
) {
    val canSave: Boolean get() = !isLoading && !missing && title.isNotBlank()

    /** Tome saisi, `null` s'il est vide ; `NaN` s'il est illisible (l'écran le signale). */
    val parsedSeriesIndex: Float? get() = seriesIndexText.trim().replace(',', '.').toFloatOrNull()

    val isSeriesIndexValid: Boolean
        get() = seriesIndexText.isBlank() || (parsedSeriesIndex != null && parsedSeriesIndex!! >= 0f)
}

sealed interface PublicationInfoIntent {
    data class Load(val publicationId: String) : PublicationInfoIntent
    data class SetTitle(val title: String) : PublicationInfoIntent
    data class SetAuthors(val authors: String) : PublicationInfoIntent
    data class SetSeries(val seriesName: String) : PublicationInfoIntent
    data class SetSeriesIndex(val index: String) : PublicationInfoIntent
    data object Save : PublicationInfoIntent
}

sealed interface PublicationInfoEffect {
    data object Saved : PublicationInfoEffect
    data object Missing : PublicationInfoEffect
}

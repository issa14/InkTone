package com.inktone.feature.library

import com.inktone.domain.valueobject.ContentLanguage

/**
 * Écran « Infos du livre » : correction du titre, des auteurs (un par ligne), de la série
 * et de son tome, et de la langue.
 */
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
    val seriesName: String = "",
    /** Tome saisi : « 2 », « 1,5 » ou « 1.5 » ; vide = sans numéro. */
    val volumeText: String = "",
    val loadedSeriesName: String = "",
    val loadedVolumeText: String = "",
    /** La série a déjà été corrigée à la main : aucun recalcul ne la touche plus. */
    val isSeriesManual: Boolean = false,
) {
    /** Tome saisi, `null` sans numéro ou saisie invalide (voir [isVolumeValid]). */
    val volume: Float? get() = parseVolume(volumeText)

    val isVolumeValid: Boolean get() = volumeText.isBlank() || volume != null

    /** Série ou tome modifié : l'enregistrement pose une correction manuelle. */
    val seriesChanged: Boolean
        get() = seriesName.trim() != loadedSeriesName.trim() || volume != parseVolume(loadedVolumeText)

    /** Mention sous les champs : la correction est en place, ou le sera à l'enregistrement. */
    val showManualSeriesNote: Boolean get() = isSeriesManual || seriesChanged

    val canSave: Boolean get() = !isLoading && !missing && title.isNotBlank() && isVolumeValid
}

/** Tome saisi en nombre positif ou nul, virgule ou point décimal ; `null` si vide ou invalide. */
internal fun parseVolume(text: String): Float? =
    text.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toFloatOrNull()?.takeIf { it >= 0f && it.isFinite() }

/** Tome en texte de saisie : « 2 », « 1,5 » — le repère [tomeLabel] sans son « T ». */
internal fun volumeText(index: Float?): String = tomeLabel(index)?.removePrefix("T").orEmpty()

sealed interface PublicationInfoIntent {
    data class Load(val publicationId: String) : PublicationInfoIntent
    data class SetTitle(val title: String) : PublicationInfoIntent
    data class SetAuthors(val authors: String) : PublicationInfoIntent
    data class SetLanguage(val language: ContentLanguage) : PublicationInfoIntent
    data class SetSeriesName(val name: String) : PublicationInfoIntent
    data class SetVolume(val text: String) : PublicationInfoIntent
    data object Save : PublicationInfoIntent
}

sealed interface PublicationInfoEffect {
    data object Saved : PublicationInfoEffect
    data object Missing : PublicationInfoEffect
}

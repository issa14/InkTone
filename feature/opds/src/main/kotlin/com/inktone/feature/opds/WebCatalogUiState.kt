package com.inktone.feature.opds

import com.inktone.core.ui.UiText

/**
 * État de la vue web d'un catalogue site web (plan Catalogues web, tâche 1.5). La
 * page elle-même vit dans la `WebView` ; l'état n'en garde que ce que l'écran
 * affiche et ce qu'il faut pour la rouvrir au même endroit.
 */
data class WebCatalogUiState(
    val catalogName: String = "",
    /** Page d'accueil du site ; null tant que le catalogue n'est pas lu. */
    val startUrl: String? = null,
    /** Page affichée, rechargée si l'écran est recréé (rotation). */
    val currentUrl: String? = null,
    val pageTitle: String? = null,
    /** Avancement du chargement, de 0 à 100 ; 100 quand rien ne charge. */
    val progress: Int = 100,
)

sealed interface WebCatalogIntent {
    data class UrlChanged(val url: String) : WebCatalogIntent
    data class TitleReceived(val title: String) : WebCatalogIntent
    data class ProgressChanged(val progress: Int) : WebCatalogIntent

    /**
     * La page demande un téléchargement ; [fileName] est déduit de l'adresse et des en-têtes.
     * [pageUrl] et [userAgent] sont ceux de la vue web, repris par le téléchargement.
     */
    data class DownloadRequested(
        val url: String,
        val fileName: String,
        val mimeType: String?,
        val pageUrl: String? = null,
        val userAgent: String? = null,
    ) : WebCatalogIntent
}

sealed interface WebCatalogEffect {
    /** Catalogue introuvable (supprimé entre-temps). */
    data object Close : WebCatalogEffect
    data class ShowMessage(val message: UiText) : WebCatalogEffect
    data class DownloadComplete(val bookTitle: String, val publicationId: String) : WebCatalogEffect
}

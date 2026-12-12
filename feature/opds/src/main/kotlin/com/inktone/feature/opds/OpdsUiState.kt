package com.inktone.feature.opds

import com.inktone.core.ui.UiText
import com.inktone.domain.model.CatalogKind
import com.inktone.domain.model.OpdsCatalog
import com.inktone.domain.model.OpdsItem
import com.inktone.domain.service.OpdsDownloadFailure
import com.inktone.domain.service.OpdsFailureReason

/**
 * État unique de l'écran OPDS (Lot 13, ADR-023, ADR-012) — type scellé
 * unique porté par un seul `StateFlow`, jamais deux flux qui pourraient
 * diverger. [Dashboard] (tableau de bord des catalogues) et [Feed]
 * (navigation dans un flux) sont les deux faces du même écran : la
 * navigation interne au catalogue est un état de présentation pur, pas
 * une route de navigation.
 */
sealed interface OpdsUiState {
    data class Dashboard(
        val catalogs: List<OpdsCatalog> = emptyList(),
        val isLoading: Boolean = true,
        /** Feuille d'ajout ou de modification ouverte, ou null. */
        val sheet: CatalogSheet? = null,
    ) : OpdsUiState

    data class Feed(
        val title: UiText,
        val items: List<OpdsItem> = emptyList(),
        val nextPageUrl: String? = null,
        val searchTemplateUrl: String? = null,
        val isLoading: Boolean = true,
        val isLoadingMore: Boolean = false,
        val error: OpdsErrorUi? = null,
        /** Catalogue courant — résout l'auth Basic Auth des couvertures, jamais affiché. */
        val catalogId: String? = null,
        /** État du téléchargement de chaque livre, par lien d'acquisition (audit UX C10). */
        val downloads: Map<String, OpdsBookDownload> = emptyMap(),
    ) : OpdsUiState
}

/**
 * Feuille d'ajout ([editing] null) ou de modification d'un catalogue. L'ajout sonde
 * l'adresse avant d'enregistrer ([isChecking]) : la feuille reste ouverte sur [error].
 */
data class CatalogSheet(
    val editing: OpdsCatalog? = null,
    val isChecking: Boolean = false,
    val error: UiText? = null,
)

/** Erreur affichable d'un flux OPDS — cause typée + message humain. */
data class OpdsErrorUi(
    val reason: OpdsFailureReason,
    val message: UiText,
)

/**
 * Message montré pour un échec OPDS : dérivé du motif, jamais du texte
 * technique du client HTTP ou du parseur (audit UI P1-13).
 */
internal fun opdsFailureMessage(reason: OpdsFailureReason): UiText = UiText(
    when (reason) {
        OpdsFailureReason.UNAUTHORIZED -> R.string.opds_error_unauthorized
        OpdsFailureReason.NOT_FOUND -> R.string.opds_error_not_found
        OpdsFailureReason.MALFORMED_FEED -> R.string.opds_error_malformed
        OpdsFailureReason.UNSUPPORTED_FORMAT -> R.string.opds_error_unsupported
        OpdsFailureReason.NON_DOWNLOADABLE_ACQUISITION -> R.string.opds_error_not_downloadable
        OpdsFailureReason.RECEIVED_WEB_PAGE -> R.string.opds_error_web_page
        OpdsFailureReason.BLOCKED -> R.string.opds_error_blocked
        OpdsFailureReason.SERVER_ERROR -> R.string.opds_error_server
        OpdsFailureReason.INVALID_ADDRESS -> R.string.opds_error_invalid_address
        OpdsFailureReason.NETWORK -> R.string.opds_error_network
        OpdsFailureReason.UNKNOWN -> R.string.opds_error_unknown
    },
)

/** Message d'un téléchargement échoué : le titre, puis la cause quand elle est connue. */
internal fun downloadFailureMessage(bookTitle: String, failure: OpdsDownloadFailure?): UiText {
    val cause = when (failure) {
        OpdsDownloadFailure.CREDENTIALS_REFUSED -> R.string.opds_cause_credentials
        OpdsDownloadFailure.FILE_NOT_FOUND -> R.string.opds_cause_not_found
        OpdsDownloadFailure.NETWORK -> R.string.opds_cause_network
        OpdsDownloadFailure.DRM_PROTECTED -> R.string.opds_cause_drm
        OpdsDownloadFailure.CORRUPTED -> R.string.opds_cause_corrupted
        OpdsDownloadFailure.UNSUPPORTED_FORMAT -> R.string.opds_cause_unsupported
        OpdsDownloadFailure.WEB_PAGE_RECEIVED -> R.string.opds_cause_web_page
        null -> return UiText(R.string.opds_download_failed, bookTitle)
    }
    return UiText(R.string.opds_download_failed_cause, bookTitle, UiText(cause))
}

sealed interface OpdsIntent {
    data class OpenCatalog(val catalog: OpdsCatalog) : OpdsIntent
    data class OpenNavigation(val item: OpdsItem.Navigation) : OpdsIntent
    data object GoBack : OpdsIntent
    data object OpenAddSheet : OpdsIntent
    data class OpenEditSheet(val catalog: OpdsCatalog) : OpdsIntent
    data object DismissSheet : OpdsIntent

    /** Ajout depuis la feuille : la nature du catalogue est détectée à partir de l'adresse. */
    data class AddCatalog(
        val name: String,
        val rootUrl: String,
        val username: String?,
        val password: String?,
    ) : OpdsIntent

    /** Suggestion de l'écran vide, de nature connue : ajoutée sans sonder l'adresse. */
    /** Ouvre le catalogue de livres gratuits en français, ajouté au besoin (audit UX 3). */
    data object OpenFreeBooks : OpdsIntent
    data class AddSuggestedCatalog(val name: String, val rootUrl: String, val kind: CatalogKind) : OpdsIntent
    data class RemoveCatalog(val id: String) : OpdsIntent
    data class UpdateCatalog(
        val id: String,
        val name: String,
        val rootUrl: String,
        val username: String?,
        val password: String?,
        val kind: CatalogKind,
    ) : OpdsIntent
    data class LoadNextPage(val nextPageUrl: String) : OpdsIntent
    /** Recharge le flux courant apres un echec — sans cet intent, une erreur reseau est un cul-de-sac. */
    data object RetryFeed : OpdsIntent
    data class Search(val query: String) : OpdsIntent
    data class DownloadBook(val item: OpdsItem.Book) : OpdsIntent
}

/** Effets ponctuels (canal dédié MVI) — jamais dérivés de l'état. */
sealed interface OpdsEffect {
    data object CloseScreen : OpdsEffect
    data class ShowMessage(val message: UiText) : OpdsEffect
    data class DownloadComplete(val bookTitle: String, val publicationId: String) : OpdsEffect

    /** Un site web s'ouvre dans sa propre vue, hors de la navigation OPDS. */
    data class OpenWebCatalog(val catalogId: String) : OpdsEffect
}

/** Avancement du téléchargement d'un livre de catalogue. */
enum class OpdsBookDownload { IN_PROGRESS, DONE }

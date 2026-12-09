package com.inktone.domain.usecase

import com.inktone.domain.service.CatalogDiscovery
import com.inktone.domain.service.CatalogProbe
import com.inktone.domain.service.OpdsCredentials

/** Résultat de la détection d'une adresse de catalogue. */
sealed interface CatalogDetection {
    data class Opds(val feedUrl: String, val foundInPage: Boolean) : CatalogDetection
    data class WebSite(val url: String) : CatalogDetection
    data class Failure(val discovery: CatalogDiscovery.Failure) : CatalogDetection

    /** Identifiants saisis pour une adresse sans flux OPDS : un site web s'ajoute sans eux. */
    data object CredentialsWithoutFeed : CatalogDetection
}

/**
 * Détermine, à l'ajout d'un catalogue, si l'adresse saisie est un flux OPDS, une
 * page qui en annonce un, ou un site web (plan Catalogues web, tâche 1.3). Une
 * adresse sans schéma (`beq.ebooksgratuits.com`) est sondée en `https://`.
 * Les identifiants vont ensemble, comme dans [AddCatalogUseCase].
 */
class DetectCatalogUseCase(
    private val probe: CatalogProbe,
) {
    suspend operator fun invoke(address: String, username: String?, password: String?): CatalogDetection {
        require(address.isNotBlank()) { "address ne peut pas être vide" }
        val hasUsername = !username.isNullOrBlank()
        require(hasUsername == !password.isNullOrBlank()) { "username et password doivent être fournis ensemble" }

        val credentials = if (hasUsername) OpdsCredentials(username!!.trim(), password!!) else null
        return when (val discovery = probe.probe(withScheme(address.trim()), credentials)) {
            is CatalogDiscovery.Opds -> CatalogDetection.Opds(discovery.feedUrl, discovery.foundInPage)
            is CatalogDiscovery.WebSite ->
                if (credentials != null) CatalogDetection.CredentialsWithoutFeed else CatalogDetection.WebSite(discovery.url)
            is CatalogDiscovery.Failure -> CatalogDetection.Failure(discovery)
        }
    }

    private fun withScheme(address: String): String =
        if (address.contains("://")) address else "https://$address"
}

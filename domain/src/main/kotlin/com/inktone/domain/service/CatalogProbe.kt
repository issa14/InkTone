package com.inktone.domain.service

/** Ce qu'une adresse saisie dans « Ajouter un catalogue » s'est révélée être. */
sealed interface CatalogDiscovery {
    /**
     * Un flux OPDS à [feedUrl] : l'adresse elle-même, ou le flux qu'une page web
     * annonce par une balise `<link>` ([foundInPage]).
     */
    data class Opds(val feedUrl: String, val foundInPage: Boolean) : CatalogDiscovery

    /** Un site web sans flux annoncé, à parcourir dans une vue web depuis [url]. */
    data class WebSite(val url: String) : CatalogDiscovery

    data class Failure(val reason: OpdsFailureReason, val message: String) : CatalogDiscovery
}

/**
 * Sonde une adresse pour savoir si elle sert un flux OPDS, une page qui en annonce
 * un, ou un simple site web. L'implémentation (`infrastructure:opds`) fait une
 * requête et ne contourne jamais une protection anti-robot : un refus d'accès
 * vaut site web, que la vue web saura ouvrir.
 */
interface CatalogProbe {
    suspend fun probe(url: String, credentials: OpdsCredentials?): CatalogDiscovery
}

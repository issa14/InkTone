package com.inktone.domain.model

/**
 * Nature d'un catalogue : un flux [OPDS] parcouru nativement, ou un [WEB] site de
 * livres sans flux, parcouru dans une vue web dont les téléchargements sont importés.
 */
enum class CatalogKind { OPDS, WEB }

/**
 * Catalogue en ligne (Lot 13, Volet 1, ADR-023) — une source de bibliothèque
 * distante, jamais une position de lecture (la navigation OPDS ne touche
 * jamais [com.inktone.domain.valueobject.Locator]).
 *
 * [hasCredentials] est porté par le modèle pour que l'UI sache afficher
 * un badge « protégé » sans jamais manipuler les identifiants eux-mêmes :
 * ils vivent chiffrés dans `OpdsCredentialsStore`, pas ici.
 *
 * Un site [CatalogKind.WEB] n'a ni recherche OpenSearch ni identifiants Basic :
 * la connexion éventuelle se fait dans la page même.
 */
data class OpdsCatalog(
    val id: String,
    val name: String,
    val rootUrl: String,
    val searchTemplateUrl: String?,
    val hasCredentials: Boolean,
    val kind: CatalogKind = CatalogKind.OPDS,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
        require(name.isNotBlank()) { "name ne peut pas être vide" }
        require(rootUrl.isNotBlank()) { "rootUrl ne peut pas être vide" }
        require(kind == CatalogKind.OPDS || searchTemplateUrl == null) { "un site web n'a pas de recherche OpenSearch" }
        require(kind == CatalogKind.OPDS || !hasCredentials) { "un site web n'a pas d'identifiants Basic" }
    }
}

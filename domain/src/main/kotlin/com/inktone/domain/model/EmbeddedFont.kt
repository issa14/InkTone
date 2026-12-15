package com.inktone.domain.model

/**
 * Police intégrée au livre, déclarée par un `@font-face` de son CSS : la face [weight] /
 * [italic] de la famille [family], dans le fichier [href] de la publication.
 *
 * @param family nom de la famille, en minuscules, tel que le citent les [Span.fontFamily].
 * @param href chemin du fichier dans la publication, depuis sa racine.
 */
data class EmbeddedFont(
    val family: String,
    val href: String,
    val weight: Int = 400,
    val italic: Boolean = false,
) {
    init {
        require(family.isNotBlank()) { "Une police intégrée a un nom de famille" }
        require(href.isNotBlank()) { "Une police intégrée a un fichier" }
        require(weight in 1..1000) { "Graisse CSS hors de 1..1000 : $weight" }
    }
}

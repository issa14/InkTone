package com.inktone.domain.model

/**
 * Provenance de la série effective d'un livre, par ordre de confiance décroissant.
 *
 * La première source qui répond l'emporte ; une source de rang inférieur ne remplace jamais
 * une source de rang supérieur. [MANUAL] est une décision de l'utilisateur : aucun calcul ne
 * la réécrit.
 */
enum class SeriesSource {
    /** Surcharge manuelle : décision de l'utilisateur, jamais recalculée. */
    MANUAL,

    /** `calibre:series` ou `belongs-to-collection`, après filtre des métadonnées poubelle. */
    METADATA,

    /** Nom de série et tome écrits dans le titre (« Série - Tome 4 - Œuvre »). */
    TITLE_MARKER,

    /** Le titre commence par le nom d'une série déjà établie, avec un auteur commun. */
    KNOWN_SERIES,

    /** Préfixe de titre commun à au moins deux œuvres distinctes du même auteur. */
    TITLE_PREFIX,
}

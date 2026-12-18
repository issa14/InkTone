package com.inktone.domain.model

/** Ce qui part sur le réseau pour chercher un livre : son titre, son premier auteur, sa langue. Rien d'autre (ADR-010). */
data class MetadataQuery(
    val title: String,
    val author: String?,
    val language: String?,
) {
    init {
        require(title.isNotBlank()) { "title ne peut pas être vide" }
    }
}

/** Fiche trouvée en ligne ; [title] et [authors] disent au lecteur quel livre a été reconnu. */
data class OnlineMetadata(
    val title: String,
    val authors: List<String>,
    val description: String?,
    val subjects: List<String>,
    val coverUrl: String?,
) {
    /** Genres que ces sujets donneraient au livre. */
    val genres: Set<Genre> get() = genresOf(subjects)
}

sealed interface OnlineMetadataLookup {
    data class Found(val metadata: OnlineMetadata) : OnlineMetadataLookup
    data object NotFound : OnlineMetadataLookup

    /** Pas de réseau, ou le service ne répond pas. */
    data object Unreachable : OnlineMetadataLookup

    /** Réglage coupé : rien n'a été envoyé. */
    data object Disabled : OnlineMetadataLookup
}

/** Champs de la fiche trouvée que le lecteur garde ; `null` laisse le champ du livre tel quel. */
data class OnlineMetadataSelection(
    val description: String? = null,
    val subjects: List<String>? = null,
    val coverUrl: String? = null,
) {
    val isEmpty: Boolean get() = description == null && subjects == null && coverUrl == null
}

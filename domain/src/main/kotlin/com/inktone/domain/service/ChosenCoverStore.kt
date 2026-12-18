package com.inktone.domain.service

/** Image choisie par le lecteur comme couverture, copiée parmi les couvertures de l'app. */
data class StoredCover(val coverUri: String, val aspectRatio: Float) {
    init {
        require(aspectRatio > 0f) { "aspectRatio doit être strictement positif" }
    }
}

/**
 * Enregistre une image de la galerie comme couverture d'un livre : copie réduite dans le stockage
 * privé de l'app, l'image d'origine pouvant disparaître ou changer.
 */
fun interface ChosenCoverStore {
    /** `null` si l'image [imageUri] est illisible ou l'écriture impossible : rien n'est laissé derrière. */
    suspend fun store(publicationId: String, imageUri: String): StoredCover?
}

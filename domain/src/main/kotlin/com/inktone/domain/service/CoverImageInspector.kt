package com.inktone.domain.service

/**
 * Lit le format d'une image de couverture déjà enregistrée, sans la décoder : de quoi
 * renseigner [com.inktone.domain.model.Publication.coverAspectRatio] des livres importés
 * avant que le format ne soit mesuré à l'import.
 */
interface CoverImageInspector {
    /** Largeur / hauteur de l'image [coverUri] (chemin local ou `content://`), `null` si illisible. */
    suspend fun aspectRatio(coverUri: String): Float?
}

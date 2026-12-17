package com.inktone.domain.model

/**
 * Police TTF ou OTF importée par le lecteur dans le stockage interne de l'app.
 */
data class ImportedFont(
    val id: String,
    val displayName: String,
    val filePath: String,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
        require(displayName.isNotBlank()) { "displayName ne peut pas être vide" }
        require(filePath.isNotBlank()) { "filePath ne peut pas être vide" }
    }
}

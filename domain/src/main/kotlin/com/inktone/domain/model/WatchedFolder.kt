package com.inktone.domain.model

/** Dossier dont les nouveaux livres s'importent seuls, choisi par le Storage Access Framework (K5). */
data class WatchedFolder(
    val treeUri: String,
    /** Nom affiché du dossier, tel que le fournisseur le donne ; `null` s'il ne le donne pas. */
    val name: String?,
    /** Dernière vérification réussie ; `null` = jamais vérifié. */
    val lastScanAt: Long?,
) {
    init {
        require(treeUri.isNotBlank()) { "treeUri ne peut pas être vide" }
    }
}

/** Fichier de livre trouvé dans le dossier surveillé ; taille et date disent s'il a changé. */
data class FolderDocument(
    val uri: String,
    val size: Long,
    val lastModified: Long,
) {
    init {
        require(uri.isNotBlank()) { "uri ne peut pas être vide" }
    }
}

/** Le nom désigne un format que l'import sait lire : le dossier peut contenir bien d'autres fichiers. */
fun isImportableFileName(fileName: String): Boolean {
    val name = fileName.lowercase()
    return PublicationFormat.entries.any { name.endsWith(".${it.fileExtension}") }
}

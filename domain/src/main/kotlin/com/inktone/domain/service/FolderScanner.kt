package com.inktone.domain.service

import com.inktone.domain.model.FolderDocument

/** Parcours d'un dossier choisi par le Storage Access Framework (K5, ADR-015). */
interface FolderScanner {
    /** Garde l'accès au dossier [treeUri] après redémarrage ; faux si le fournisseur le refuse. */
    suspend fun takePermission(treeUri: String): Boolean
    suspend fun releasePermission(treeUri: String)
    suspend fun displayName(treeUri: String): String?

    /** Livres du dossier et de ses sous-dossiers ; `null` si le dossier est devenu inaccessible. */
    suspend fun listBooks(treeUri: String): List<FolderDocument>?
}

/** Vérification du dossier surveillé à l'ouverture de l'app et en tâche de fond. */
interface WatchedFolderScheduler {
    /** Vérifie tout de suite, puis toutes les quelques heures. */
    fun schedule()
    fun cancel()
}

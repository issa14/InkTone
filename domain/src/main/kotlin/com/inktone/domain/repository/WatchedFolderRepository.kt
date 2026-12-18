package com.inktone.domain.repository

import com.inktone.domain.model.FolderDocument
import com.inktone.domain.model.WatchedFolder
import kotlinx.coroutines.flow.Flow

/** Dossier surveillé et fichiers déjà vus, pour n'importer que les nouveaux. */
interface WatchedFolderRepository {
    fun observe(): Flow<WatchedFolder?>
    suspend fun get(): WatchedFolder?

    /** Remplace le dossier surveillé ; les fichiers vus de l'ancien sont oubliés. */
    suspend fun set(treeUri: String, name: String?)
    suspend fun clear()

    suspend fun seenDocuments(): List<FolderDocument>

    /** Fichiers vus à la dernière vérification, à sa date [scannedAt]. */
    suspend fun recordScan(documents: List<FolderDocument>, scannedAt: Long)
}

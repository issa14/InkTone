package com.inktone.infrastructure.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Dossier surveillé (MIGRATION_75_76) : une seule ligne, `id = 0`. */
@Entity(tableName = "watched_folder")
data class WatchedFolderEntity(
    @PrimaryKey val id: Int = 0,
    val treeUri: String,
    val name: String?,
    val lastScanAt: Long?,
)

/** Fichier du dossier surveillé vu à la dernière vérification (MIGRATION_75_76). */
@Entity(tableName = "watched_folder_documents")
data class WatchedFolderDocumentEntity(
    @PrimaryKey val uri: String,
    val size: Long,
    val lastModified: Long,
)

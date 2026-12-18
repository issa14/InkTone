package com.inktone.infrastructure.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.inktone.infrastructure.database.entity.WatchedFolderDocumentEntity
import com.inktone.infrastructure.database.entity.WatchedFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class WatchedFolderDao {
    @Query("SELECT * FROM watched_folder WHERE id = 0")
    abstract fun observe(): Flow<WatchedFolderEntity?>

    @Query("SELECT * FROM watched_folder WHERE id = 0")
    abstract suspend fun get(): WatchedFolderEntity?

    @Query("SELECT * FROM watched_folder_documents")
    abstract suspend fun documents(): List<WatchedFolderDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun upsertFolder(folder: WatchedFolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertDocuments(documents: List<WatchedFolderDocumentEntity>)

    @Query("DELETE FROM watched_folder")
    protected abstract suspend fun deleteFolder()

    @Query("DELETE FROM watched_folder_documents")
    protected abstract suspend fun deleteDocuments()

    @Query("UPDATE watched_folder SET lastScanAt = :scannedAt WHERE id = 0")
    protected abstract suspend fun setLastScan(scannedAt: Long)

    /** Nouveau dossier : les fichiers vus de l'ancien n'ont plus de sens. */
    @Transaction
    open suspend fun replaceFolder(folder: WatchedFolderEntity) {
        deleteDocuments()
        upsertFolder(folder)
    }

    @Transaction
    open suspend fun clear() {
        deleteDocuments()
        deleteFolder()
    }

    /** Les fichiers vus deviennent ceux de cette vérification : un fichier retiré du dossier en sort. */
    @Transaction
    open suspend fun recordScan(documents: List<WatchedFolderDocumentEntity>, scannedAt: Long) {
        deleteDocuments()
        insertDocuments(documents)
        setLastScan(scannedAt)
    }
}

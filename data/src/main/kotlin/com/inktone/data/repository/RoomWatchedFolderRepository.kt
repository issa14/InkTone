package com.inktone.data.repository

import com.inktone.domain.model.FolderDocument
import com.inktone.domain.model.WatchedFolder
import com.inktone.domain.repository.WatchedFolderRepository
import com.inktone.infrastructure.database.dao.WatchedFolderDao
import com.inktone.infrastructure.database.entity.WatchedFolderDocumentEntity
import com.inktone.infrastructure.database.entity.WatchedFolderEntity
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomWatchedFolderRepository @Inject constructor(
    private val dao: WatchedFolderDao,
) : WatchedFolderRepository {
    override fun observe(): Flow<WatchedFolder?> = dao.observe().map { it?.toDomain() }
    override suspend fun get(): WatchedFolder? = dao.get()?.toDomain()

    override suspend fun set(treeUri: String, name: String?) =
        dao.replaceFolder(WatchedFolderEntity(treeUri = treeUri, name = name, lastScanAt = null))

    override suspend fun clear() = dao.clear()

    override suspend fun seenDocuments(): List<FolderDocument> =
        dao.documents().map { FolderDocument(it.uri, it.size, it.lastModified) }

    override suspend fun recordScan(documents: List<FolderDocument>, scannedAt: Long) =
        dao.recordScan(documents.map { WatchedFolderDocumentEntity(it.uri, it.size, it.lastModified) }, scannedAt)

    private fun WatchedFolderEntity.toDomain() = WatchedFolder(treeUri, name, lastScanAt)
}

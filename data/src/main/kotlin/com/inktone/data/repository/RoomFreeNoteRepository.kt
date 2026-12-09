package com.inktone.data.repository

import com.inktone.data.mapper.toDomain
import com.inktone.data.mapper.toEntity
import com.inktone.domain.model.FreeNote
import com.inktone.domain.repository.FreeNoteRepository
import com.inktone.infrastructure.database.dao.FreeNoteDao
import com.inktone.infrastructure.database.dao.SyncTombstoneDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomFreeNoteRepository @Inject constructor(
    private val dao: FreeNoteDao,
    private val tombstones: SyncTombstoneDao,
) : FreeNoteRepository {
    override fun observeAll(): Flow<List<FreeNote>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getById(id: String): FreeNote? =
        dao.getById(id)?.toDomain()

    override suspend fun upsert(note: FreeNote) =
        dao.upsert(note.toEntity())

    // La suppression écrit sa tombe dans la même transaction (audit UX D61).
    override suspend fun delete(id: String) =
        tombstones.deleteFreeNote(id, System.currentTimeMillis())

    override suspend fun setPinned(id: String, isPinned: Boolean) =
        dao.setPinned(id, isPinned, System.currentTimeMillis())

    override suspend fun getAll(): List<FreeNote> =
        dao.getAll().map { it.toDomain() }
}

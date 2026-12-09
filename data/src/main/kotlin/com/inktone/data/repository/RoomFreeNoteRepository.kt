package com.inktone.data.repository

import com.inktone.data.mapper.toDomain
import com.inktone.data.mapper.toEntity
import com.inktone.domain.model.FreeNote
import com.inktone.domain.repository.FreeNoteRepository
import com.inktone.infrastructure.database.dao.FreeNoteDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomFreeNoteRepository @Inject constructor(
    private val dao: FreeNoteDao,
) : FreeNoteRepository {
    override fun observeAll(): Flow<List<FreeNote>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getById(id: String): FreeNote? =
        dao.getById(id)?.toDomain()

    override suspend fun upsert(note: FreeNote) =
        dao.upsert(note.toEntity())

    override suspend fun delete(id: String) =
        dao.delete(id)

    override suspend fun setPinned(id: String, isPinned: Boolean) =
        dao.setPinned(id, isPinned)

    override suspend fun getAll(): List<FreeNote> =
        dao.getAll().map { it.toDomain() }
}

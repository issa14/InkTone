package com.inktone.domain.repository

import com.inktone.domain.model.FreeNote
import kotlinx.coroutines.flow.Flow

interface FreeNoteRepository {
    fun observeAll(): Flow<List<FreeNote>>
    suspend fun getById(id: String): FreeNote?
    suspend fun upsert(note: FreeNote)
    suspend fun delete(id: String)
    suspend fun setPinned(id: String, isPinned: Boolean)
    suspend fun getAll(): List<FreeNote>
}

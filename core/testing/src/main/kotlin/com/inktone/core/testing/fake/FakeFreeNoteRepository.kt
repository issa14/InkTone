package com.inktone.core.testing.fake

import com.inktone.domain.model.FreeNote
import com.inktone.domain.repository.FreeNoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeFreeNoteRepository : FreeNoteRepository {
    val state = MutableStateFlow<List<FreeNote>>(emptyList())

    override fun observeAll(): Flow<List<FreeNote>> = state.asStateFlow()

    override suspend fun getById(id: String): FreeNote? = state.value.firstOrNull { it.id == id }

    override suspend fun upsert(note: FreeNote) {
        val current = state.value.toMutableList()
        val index = current.indexOfFirst { it.id == note.id }
        if (index >= 0) current[index] = note else current.add(note)
        state.value = current
    }

    override suspend fun delete(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun setPinned(id: String, isPinned: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(isPinned = isPinned) else it }
    }

    override suspend fun getAll(): List<FreeNote> = state.value
}

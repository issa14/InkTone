package com.inktone.domain.usecase

import com.inktone.domain.model.FreeNote
import com.inktone.domain.repository.FreeNoteRepository

class SaveFreeNoteUseCase(
    private val repository: FreeNoteRepository,
) {
    suspend operator fun invoke(note: FreeNote) {
        repository.upsert(note)
    }
}

package com.inktone.domain.usecase

import com.inktone.domain.repository.FreeNoteRepository

class DeleteFreeNoteUseCase(
    private val repository: FreeNoteRepository,
) {
    suspend operator fun invoke(id: String) {
        repository.delete(id)
    }
}

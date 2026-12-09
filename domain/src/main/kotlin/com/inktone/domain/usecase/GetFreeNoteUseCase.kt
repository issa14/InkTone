package com.inktone.domain.usecase

import com.inktone.domain.model.FreeNote
import com.inktone.domain.repository.FreeNoteRepository

class GetFreeNoteUseCase(
    private val repository: FreeNoteRepository,
) {
    suspend operator fun invoke(id: String): FreeNote? = repository.getById(id)
}

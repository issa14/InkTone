package com.inktone.domain.repository

import com.inktone.domain.model.ImportedFont
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Catalogue des polices TTF/OTF importées par l'utilisateur.
 */
interface ImportedFontRepository {
    fun observe(): Flow<List<ImportedFont>>
    suspend fun list(): List<ImportedFont>
    suspend fun importFromUri(uri: String): Result<ImportedFont>
    suspend fun delete(fontId: String)
}

object EmptyImportedFontRepository : ImportedFontRepository {
    override fun observe(): Flow<List<ImportedFont>> = flowOf(emptyList())
    override suspend fun list(): List<ImportedFont> = emptyList()
    override suspend fun importFromUri(uri: String): Result<ImportedFont> =
        Result.failure(UnsupportedOperationException("Aucun stockage de polices configuré"))
    override suspend fun delete(fontId: String) = Unit
}

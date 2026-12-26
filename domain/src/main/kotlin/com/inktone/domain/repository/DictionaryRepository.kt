package com.inktone.domain.repository

import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.InstalledDictionary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Dictionnaires hors ligne (format StarDict) importés par le lecteur, consultés sans réseau. */
interface DictionaryRepository {
    fun observe(): Flow<List<InstalledDictionary>>

    /**
     * Importe les fichiers choisis : une archive, ou les fichiers d'un dictionnaire (`.ifo`, `.idx`,
     * `.dict`). Rend les dictionnaires ajoutés ; un échec ne laisse rien d'installé à moitié.
     */
    suspend fun import(uris: List<String>): Result<List<InstalledDictionary>>

    suspend fun delete(id: String)

    /**
     * Articles de chaque dictionnaire pour la première des [forms] qu'il connaît, les définitions avant les
     * traductions. Ceux d'une autre langue que [language] se taisent : « pain » n'est pas une douleur en français.
     */
    suspend fun lookup(forms: List<String>, language: String?): List<DictionaryEntry>
}

object EmptyDictionaryRepository : DictionaryRepository {
    override fun observe(): Flow<List<InstalledDictionary>> = flowOf(emptyList())
    override suspend fun import(uris: List<String>): Result<List<InstalledDictionary>> =
        Result.failure(UnsupportedOperationException("Aucun stockage de dictionnaires configuré"))
    override suspend fun delete(id: String) = Unit
    override suspend fun lookup(forms: List<String>, language: String?): List<DictionaryEntry> = emptyList()
}

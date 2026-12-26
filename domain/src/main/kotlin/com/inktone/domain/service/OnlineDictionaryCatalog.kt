package com.inktone.domain.service

import com.inktone.domain.model.OnlineDictionary

/** Catalogue de dictionnaires libres, contacté seulement au geste du lecteur. */
interface OnlineDictionaryCatalog {

    /** Dictionnaires de définitions, connus sans réseau. */
    fun definitions(): List<OnlineDictionary>

    /** Dictionnaires de traduction, ou `null` si le service est injoignable. */
    suspend fun list(): List<OnlineDictionary>?

    /**
     * Copie le dictionnaire dans un fichier temporaire, à rendre par [discard].
     * [onProgress] reçoit la part reçue, de 0 à 1.
     */
    suspend fun download(dictionary: OnlineDictionary, onProgress: (Float) -> Unit): DictionaryDownload

    suspend fun discard(localUri: String)
}

sealed interface DictionaryDownload {
    data class Ready(val localUri: String) : DictionaryDownload
    data object Unreachable : DictionaryDownload

    /** Le contenu reçu n'est pas celui que le catalogue annonce. */
    data object Corrupt : DictionaryDownload
}

package com.inktone.domain.usecase

import com.inktone.domain.model.DictionaryInstallOutcome
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.service.DictionaryDownload
import com.inktone.domain.service.OnlineDictionaryCatalog
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Télécharge un dictionnaire du catalogue puis l'installe ; le fichier téléchargé ne reste jamais. */
class InstallOnlineDictionaryUseCase(
    private val catalog: OnlineDictionaryCatalog,
    private val repository: DictionaryRepository,
) {
    suspend operator fun invoke(dictionary: OnlineDictionary, onProgress: (Float) -> Unit): DictionaryInstallOutcome =
        when (val download = catalog.download(dictionary, onProgress)) {
            DictionaryDownload.Unreachable -> DictionaryInstallOutcome.Unreachable
            DictionaryDownload.Corrupt -> DictionaryInstallOutcome.Failed
            is DictionaryDownload.Ready -> try {
                if (repository.import(listOf(download.localUri)).isSuccess) DictionaryInstallOutcome.Installed else DictionaryInstallOutcome.Failed
            } finally {
                withContext(NonCancellable) { catalog.discard(download.localUri) }
            }
        }
}

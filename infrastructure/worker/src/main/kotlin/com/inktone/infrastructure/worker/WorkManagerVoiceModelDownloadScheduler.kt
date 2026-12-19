package com.inktone.infrastructure.worker

import androidx.work.workDataOf
import com.inktone.domain.valueobject.ContentLanguage
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.service.VoiceModelDownloadScheduler
import com.inktone.domain.service.VoiceModelDownloadService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkManagerVoiceModelDownloadScheduler @Inject constructor(
    private val workManager: WorkManager,
    private val downloadService: VoiceModelDownloadService,
) : VoiceModelDownloadScheduler {

    override fun start(language: ContentLanguage, allowMetered: Boolean) {
        // 169 Mo : jamais sur un forfait mobile sans accord explicite (audit UX 4).
        val network = if (allowMetered) NetworkType.CONNECTED else NetworkType.UNMETERED
        val input = workDataOf(VoiceModelDownloadWorker.KEY_LANGUAGE to language.code)
        val download = OneTimeWorkRequestBuilder<VoiceModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setInputData(input)
            .addTag(TAG_DOWNLOAD)
            .build()
        // Sans contrainte réseau : une coupure du Wi-Fi n'interrompt pas la décompression.
        val install = OneTimeWorkRequestBuilder<VoiceModelInstallWorker>()
            .setInputData(input)
            .addTag(TAG_INSTALL)
            .build()
        // KEEP : un second appui pendant le téléchargement ne le relance pas. L'accord pour
        // le réseau mobile remplace le travail qui attendait le Wi-Fi.
        val policy = if (allowMetered) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        workManager.beginUniqueWork(workName(language), policy, download).then(install).enqueue()
    }

    // Effacé avant l'arrêt : l'état du travail annulé ne doit pas trouver de morceau et passer pour une pause.
    override fun cancel(language: ContentLanguage) {
        downloadService.discardDownload(language)
        workManager.cancelUniqueWork(workName(language))
    }

    override fun pause(language: ContentLanguage) {
        workManager.cancelUniqueWork(workName(language))
    }

    // Sans travail actif, les octets déjà reçus disent une pause, y compris après un redémarrage.
    override fun progress(language: ContentLanguage): Flow<VoiceDownloadProgress?> =
        workManager.getWorkInfosForUniqueWorkFlow(workName(language))
            .map { infos -> voiceDownloadProgressOf(infos) ?: downloadService.pausedDownload(language) }
            .flowOn(Dispatchers.IO)

    internal companion object {
        const val TAG_DOWNLOAD = "voice-model-download-step"
        const val TAG_INSTALL = "voice-model-install-step"
        private const val WORK_NAME = "voice-model-download"

        // Le français garde le nom d'avant le Lot Lecture anglaise : un téléchargement en cours le retrouve.
        internal fun workName(language: ContentLanguage): String =
            if (language == ContentLanguage.FRENCH) WORK_NAME else "$WORK_NAME-${language.code}"
    }
}

/**
 * État du téléchargement suivi de son installation, lu sur les deux travaux de la chaîne.
 * Un échec de l'un fait échouer l'autre sans message : celui qui en porte un fait foi.
 */
internal fun voiceDownloadProgressOf(infos: List<WorkInfo>): VoiceDownloadProgress? {
    if (infos.isEmpty()) return null
    if (infos.any { it.state == WorkInfo.State.FAILED }) {
        return VoiceDownloadProgress.Failed(
            infos.firstNotNullOfOrNull { it.outputData.getString(VoiceModelDownloadWorker.KEY_ERROR) }
                ?: "Téléchargement interrompu.",
        )
    }
    if (infos.any { it.state == WorkInfo.State.CANCELLED }) return null
    val install = infos.lastOrNull { WorkManagerVoiceModelDownloadScheduler.TAG_INSTALL in it.tags }
    val download = infos.lastOrNull { WorkManagerVoiceModelDownloadScheduler.TAG_DOWNLOAD in it.tags } ?: return null
    return when {
        install?.state == WorkInfo.State.SUCCEEDED -> VoiceDownloadProgress.Complete
        download.state == WorkInfo.State.SUCCEEDED -> VoiceDownloadProgress.Installing
        download.state == WorkInfo.State.RUNNING -> VoiceDownloadProgress.InProgress(
            download.progress.getLong(VoiceModelDownloadWorker.KEY_BYTES, 0),
            download.progress.getLong(VoiceModelDownloadWorker.KEY_TOTAL, 0),
        )
        download.constraints.requiredNetworkType == NetworkType.UNMETERED -> VoiceDownloadProgress.WaitingForUnmeteredNetwork
        else -> VoiceDownloadProgress.InProgress(0, 0)
    }
}

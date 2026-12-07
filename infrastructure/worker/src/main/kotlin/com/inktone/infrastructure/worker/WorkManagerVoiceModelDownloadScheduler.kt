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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkManagerVoiceModelDownloadScheduler @Inject constructor(
    private val workManager: WorkManager,
) : VoiceModelDownloadScheduler {

    override fun start(language: ContentLanguage) {
        val request = OneTimeWorkRequestBuilder<VoiceModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(VoiceModelDownloadWorker.KEY_LANGUAGE to language.code))
            .build()
        // KEEP : un second appui pendant le téléchargement ne le relance pas.
        workManager.enqueueUniqueWork(workName(language), ExistingWorkPolicy.KEEP, request)
    }

    override fun cancel(language: ContentLanguage) {
        workManager.cancelUniqueWork(workName(language))
    }

    override fun progress(language: ContentLanguage): Flow<VoiceDownloadProgress?> =
        workManager.getWorkInfosForUniqueWorkFlow(workName(language)).map { infos ->
            val info = infos.lastOrNull() ?: return@map null
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> VoiceDownloadProgress.InProgress(0, 0)
                WorkInfo.State.RUNNING -> VoiceDownloadProgress.InProgress(
                    info.progress.getLong(VoiceModelDownloadWorker.KEY_BYTES, 0),
                    info.progress.getLong(VoiceModelDownloadWorker.KEY_TOTAL, 0),
                )
                WorkInfo.State.SUCCEEDED -> VoiceDownloadProgress.Complete
                WorkInfo.State.FAILED -> VoiceDownloadProgress.Failed(
                    info.outputData.getString(VoiceModelDownloadWorker.KEY_ERROR) ?: "Téléchargement interrompu.",
                )
                WorkInfo.State.CANCELLED -> null
            }
        }

    private companion object {
        const val WORK_NAME = "voice-model-download"

        // Le français garde le nom d'avant le Lot Lecture anglaise : un téléchargement en cours le retrouve.
        fun workName(language: ContentLanguage): String =
            if (language == ContentLanguage.FRENCH) WORK_NAME else "$WORK_NAME-${language.code}"
    }
}

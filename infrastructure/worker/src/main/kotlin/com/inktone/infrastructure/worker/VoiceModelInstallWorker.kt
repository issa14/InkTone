package com.inktone.infrastructure.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.service.VoiceModelDownloadService
import com.inktone.domain.valueobject.ContentLanguage
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Installe la voix une fois ses archives téléchargées, sans contrainte réseau : la
 * décompression prend plusieurs minutes sur la cible, et un travail sous contrainte Wi-Fi
 * était arrêté au moindre changement de réseau, puis la recommençait.
 */
@HiltWorker
class VoiceModelInstallWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val downloadService: VoiceModelDownloadService,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        runCatching { setForeground(getForegroundInfo()) }
        var result: Result = Result.failure(workDataOf(VoiceModelDownloadWorker.KEY_ERROR to "Installation interrompue."))
        val language = inputData.getString(VoiceModelDownloadWorker.KEY_LANGUAGE)?.let { ContentLanguage.parse(it) }
            ?: ContentLanguage.FRENCH
        downloadService.installVoiceModel(language).collect { progress ->
            when (progress) {
                VoiceDownloadProgress.Complete -> result = Result.success()
                is VoiceDownloadProgress.Failed ->
                    result = Result.failure(workDataOf(VoiceModelDownloadWorker.KEY_ERROR to progress.message))
                VoiceDownloadProgress.Installing, is VoiceDownloadProgress.InProgress,
                VoiceDownloadProgress.WaitingForUnmeteredNetwork, is VoiceDownloadProgress.Paused -> Unit
            }
        }
        return result
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        voiceModelForegroundInfo(applicationContext, R.string.voice_install_title, bytes = 0, total = 0)
}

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
 * Télécharge les archives de la voix neuronale (169 Mo) hors de tout écran (audit UX A7),
 * sous contrainte réseau. Leur installation est un travail à part, [VoiceModelInstallWorker],
 * qu'une coupure du Wi-Fi n'interrompt pas.
 */
@HiltWorker
class VoiceModelDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val downloadService: VoiceModelDownloadService,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        runCatching { setForeground(getForegroundInfo()) }
        var result: Result = Result.failure(workDataOf(KEY_ERROR to "Téléchargement interrompu."))
        var lastPercent = -1
        downloadService.downloadVoiceModel(inputLanguage()).collect { progress ->
            when (progress) {
                is VoiceDownloadProgress.InProgress -> {
                    setProgress(workDataOf(KEY_BYTES to progress.bytesDownloaded, KEY_TOTAL to progress.totalBytes))
                    val percent = if (progress.totalBytes > 0) (progress.bytesDownloaded * 100 / progress.totalBytes).toInt() else 0
                    if (percent != lastPercent) {
                        lastPercent = percent
                        runCatching {
                            setForeground(
                                voiceModelForegroundInfo(applicationContext, R.string.voice_download_title, progress.bytesDownloaded, progress.totalBytes),
                            )
                        }
                    }
                }
                VoiceDownloadProgress.Complete -> result = Result.success()
                is VoiceDownloadProgress.Failed -> result = Result.failure(workDataOf(KEY_ERROR to progress.message))
                // Propres à l'ordonnanceur ou à l'installation : le téléchargement ne les émet pas.
                VoiceDownloadProgress.WaitingForUnmeteredNetwork, VoiceDownloadProgress.Installing,
                is VoiceDownloadProgress.Paused -> Unit
            }
        }
        return result
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        voiceModelForegroundInfo(applicationContext, R.string.voice_download_title, bytes = 0, total = 0)

    private fun inputLanguage(): ContentLanguage =
        inputData.getString(KEY_LANGUAGE)?.let { ContentLanguage.parse(it) } ?: ContentLanguage.FRENCH

    companion object {
        const val KEY_BYTES = "bytes"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        const val KEY_LANGUAGE = "language"
    }
}

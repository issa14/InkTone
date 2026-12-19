package com.inktone.infrastructure.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.inktone.domain.repository.WatchedFolderRepository
import com.inktone.domain.usecase.ScanWatchedFolderUseCase
import com.inktone.domain.usecase.WatchedFolderScan
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Vérifie le dossier surveillé. En tâche de fond seulement ([KEY_NOTIFY]), une notification dit
 * combien de livres arrivent : à l'ouverture de l'app, la bannière d'import le montre déjà.
 */
@HiltWorker
class WatchedFolderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scanWatchedFolder: ScanWatchedFolderUseCase,
    private val repository: WatchedFolderRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val scan = scanWatchedFolder()
        if (scan is WatchedFolderScan.Done && scan.newBooks > 0 && inputData.getBoolean(KEY_NOTIFY, false)) {
            notifyNewBooks(scan.newBooks, repository.get()?.name)
        }
        return Result.success()
    }

    private fun notifyNewBooks(count: Int, folderName: String?) {
        val notifications = NotificationManagerCompat.from(applicationContext)
        if (!notifications.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    applicationContext.getString(R.string.watched_folder_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val resources = applicationContext.resources
        val launch = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(resources.getQuantityString(R.plurals.watched_folder_new_books, count, count))
            .setContentText(folderName?.let { applicationContext.getString(R.string.watched_folder_from, it) })
            .setAutoCancel(true)
            .apply {
                if (launch != null) {
                    setContentIntent(PendingIntent.getActivity(applicationContext, 0, launch, PendingIntent.FLAG_IMMUTABLE))
                }
            }
            .build()
        try {
            notifications.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission retirée entre la vérification et l'envoi : la notification est seulement perdue.
        }
    }

    companion object {
        const val KEY_NOTIFY = "notify"
        private const val CHANNEL_ID = "watched_folder"
        private const val NOTIFICATION_ID = 7_302
    }
}

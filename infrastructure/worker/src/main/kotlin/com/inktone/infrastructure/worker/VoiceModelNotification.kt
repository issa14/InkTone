package com.inktone.infrastructure.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo

/**
 * Notification de premier plan commune au téléchargement et à l'installation de la voix :
 * sans elle, WorkManager borne l'exécution à une dizaine de minutes. [total] nul : progression
 * indéterminée.
 */
internal fun voiceModelForegroundInfo(context: Context, @StringRes title: Int, bytes: Long, total: Long): ForegroundInfo {
    val manager = context.getSystemService(NotificationManager::class.java)
    // Recréé à chaque fois : Android met alors à jour son nom dans la langue courante.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(
            NotificationChannel(
                VOICE_MODEL_CHANNEL_ID,
                context.getString(R.string.voice_download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }
    val notification = NotificationCompat.Builder(context, VOICE_MODEL_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(context.getString(title))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(PROGRESS_MAX, if (total > 0) (bytes * PROGRESS_MAX / total).toInt() else 0, total <= 0)
        .build()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ForegroundInfo(VOICE_MODEL_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
        ForegroundInfo(VOICE_MODEL_NOTIFICATION_ID, notification)
    }
}

private const val VOICE_MODEL_CHANNEL_ID = "voice_model_download"
private const val VOICE_MODEL_NOTIFICATION_ID = 7_301
private const val PROGRESS_MAX = 1_000

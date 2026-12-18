package com.inktone.infrastructure.worker

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.inktone.domain.service.WatchedFolderScheduler
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Vérification immédiate, puis toutes les [INTERVAL_HOURS] heures quand la batterie le permet. */
@Singleton
class WorkManagerWatchedFolderScheduler @Inject constructor(
    private val workManager: WorkManager,
) : WatchedFolderScheduler {

    override fun schedule() {
        WatchedFolderScanOnStartup(workManager).start()
        val periodic = PeriodicWorkRequestBuilder<WatchedFolderWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
            .setInputData(workDataOf(WatchedFolderWorker.KEY_NOTIFY to true))
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
            .setInitialDelay(INTERVAL_HOURS, TimeUnit.HOURS)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, periodic)
    }

    override fun cancel() {
        workManager.cancelUniqueWork(PERIODIC_WORK)
        workManager.cancelUniqueWork(WatchedFolderScanOnStartup.WORK_NAME)
    }

    private companion object {
        const val PERIODIC_WORK = "inktone_watched_folder"
        const val INTERVAL_HOURS = 6L
    }
}

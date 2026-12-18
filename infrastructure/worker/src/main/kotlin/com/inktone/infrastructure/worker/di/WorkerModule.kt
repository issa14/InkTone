package com.inktone.infrastructure.worker.di

import android.content.Context
import androidx.work.WorkManager
import com.inktone.domain.service.ImportProgressObserver
import com.inktone.domain.service.ImportScheduler
import com.inktone.domain.service.OpdsDownloadScheduler
import com.inktone.domain.service.PreAnalysisScheduler
import com.inktone.domain.service.SeriesRecomputeScheduler
import com.inktone.domain.service.SyncScheduler
import com.inktone.domain.service.WatchedFolderScheduler
import com.inktone.infrastructure.worker.WorkManagerImportProgressObserver
import com.inktone.infrastructure.worker.WorkManagerImportScheduler
import com.inktone.infrastructure.worker.WorkManagerOpdsDownloadScheduler
import com.inktone.infrastructure.worker.WorkManagerPreAnalysisScheduler
import com.inktone.infrastructure.worker.WorkManagerSeriesRecomputeScheduler
import com.inktone.infrastructure.worker.WorkManagerVoiceModelDownloadScheduler
import com.inktone.domain.service.VoiceModelDownloadScheduler
import com.inktone.infrastructure.worker.WorkManagerSyncScheduler
import com.inktone.infrastructure.worker.WorkManagerWatchedFolderScheduler
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object WorkManagerModule {
    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ImportSchedulerModule {
    @Binds
    @Singleton
    abstract fun bindImportScheduler(impl: WorkManagerImportScheduler): ImportScheduler

    @Binds
    @Singleton
    abstract fun bindWatchedFolderScheduler(impl: WorkManagerWatchedFolderScheduler): WatchedFolderScheduler

    @Binds
    @Singleton
    abstract fun bindImportProgressObserver(impl: WorkManagerImportProgressObserver): ImportProgressObserver

    @Binds
    @Singleton
    abstract fun bindSyncScheduler(impl: WorkManagerSyncScheduler): SyncScheduler

    @Binds
    @Singleton
    abstract fun bindOpdsDownloadScheduler(impl: WorkManagerOpdsDownloadScheduler): OpdsDownloadScheduler

    @Binds
    @Singleton
    abstract fun bindPreAnalysisScheduler(impl: WorkManagerPreAnalysisScheduler): PreAnalysisScheduler

    @Binds
    @Singleton
    abstract fun bindVoiceModelDownloadScheduler(impl: WorkManagerVoiceModelDownloadScheduler): VoiceModelDownloadScheduler

    @Binds
    @Singleton
    abstract fun bindSeriesRecomputeScheduler(impl: WorkManagerSeriesRecomputeScheduler): SeriesRecomputeScheduler
}

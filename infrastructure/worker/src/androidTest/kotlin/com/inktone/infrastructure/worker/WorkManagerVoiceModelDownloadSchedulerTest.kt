package com.inktone.infrastructure.worker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.inktone.core.testing.fake.FakeVoiceModelDownloadService
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Audit UX 4 : la voix attend le Wi-Fi, sauf accord explicite pour le réseau mobile. */
@RunWith(AndroidJUnit4::class)
class WorkManagerVoiceModelDownloadSchedulerTest {

    private lateinit var context: Context
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)
    }

    @Test
    fun start_attend_un_reseau_non_facture_et_le_signale() = runBlocking {
        val scheduler = WorkManagerVoiceModelDownloadScheduler(workManager, FakeVoiceModelDownloadService(installed = false))

        scheduler.start(ContentLanguage.FRENCH)

        assertEquals(NetworkType.UNMETERED, requiredNetwork())
        assertEquals(VoiceDownloadProgress.WaitingForUnmeteredNetwork, scheduler.progress(ContentLanguage.FRENCH).first())
    }

    @Test
    fun accord_pour_le_reseau_mobile_remplace_le_travail_en_attente() = runBlocking {
        val scheduler = WorkManagerVoiceModelDownloadScheduler(workManager, FakeVoiceModelDownloadService(installed = false))
        scheduler.start(ContentLanguage.FRENCH)

        scheduler.start(ContentLanguage.FRENCH, allowMetered = true)

        assertEquals(NetworkType.CONNECTED, requiredNetwork())
        assertEquals(VoiceDownloadProgress.InProgress(0, 0), scheduler.progress(ContentLanguage.FRENCH).first())
    }

    @Test
    fun la_pause_garde_les_octets_recus_et_l_annulation_les_efface() = runBlocking {
        val service = FakeVoiceModelDownloadService(installed = false, paused = VoiceDownloadProgress.Paused(84, 169))
        val scheduler = WorkManagerVoiceModelDownloadScheduler(workManager, service)
        scheduler.start(ContentLanguage.FRENCH)

        scheduler.pause(ContentLanguage.FRENCH)
        assertEquals(VoiceDownloadProgress.Paused(84, 169), scheduler.progress(ContentLanguage.FRENCH).first())
        assertEquals(0, service.discardCount)

        scheduler.cancel(ContentLanguage.FRENCH)
        assertEquals(1, service.discardCount)
        assertEquals(null, scheduler.progress(ContentLanguage.FRENCH).first())
    }

    @Test
    fun l_installation_suit_le_telechargement_sans_contrainte_reseau() {
        WorkManagerVoiceModelDownloadScheduler(workManager, FakeVoiceModelDownloadService(installed = false)).start(ContentLanguage.FRENCH)

        assertEquals(NetworkType.UNMETERED, requiredNetwork())
        assertEquals(NetworkType.NOT_REQUIRED, requiredNetwork(WorkManagerVoiceModelDownloadScheduler.TAG_INSTALL))
    }

    @Test
    fun la_chaine_passe_par_l_installation_avant_d_etre_complete() {
        val wifi = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        fun download(state: WorkInfo.State) =
            WorkInfo(UUID.randomUUID(), state, setOf(WorkManagerVoiceModelDownloadScheduler.TAG_DOWNLOAD), constraints = wifi)
        fun install(state: WorkInfo.State, error: String? = null) = WorkInfo(
            UUID.randomUUID(), state, setOf(WorkManagerVoiceModelDownloadScheduler.TAG_INSTALL),
            outputData = error?.let { workDataOf(VoiceModelDownloadWorker.KEY_ERROR to it) } ?: Data.EMPTY,
        )

        assertEquals(
            VoiceDownloadProgress.WaitingForUnmeteredNetwork,
            voiceDownloadProgressOf(listOf(download(WorkInfo.State.ENQUEUED), install(WorkInfo.State.BLOCKED))),
        )
        assertEquals(
            VoiceDownloadProgress.Installing,
            voiceDownloadProgressOf(listOf(download(WorkInfo.State.SUCCEEDED), install(WorkInfo.State.RUNNING))),
        )
        assertEquals(
            VoiceDownloadProgress.Complete,
            voiceDownloadProgressOf(listOf(download(WorkInfo.State.SUCCEEDED), install(WorkInfo.State.SUCCEEDED))),
        )
        assertEquals(
            VoiceDownloadProgress.Failed("Extraction impossible"),
            voiceDownloadProgressOf(listOf(download(WorkInfo.State.SUCCEEDED), install(WorkInfo.State.FAILED, "Extraction impossible"))),
        )
        assertEquals(null, voiceDownloadProgressOf(listOf(download(WorkInfo.State.CANCELLED), install(WorkInfo.State.CANCELLED))))
    }

    private fun requiredNetwork(tag: String = WorkManagerVoiceModelDownloadScheduler.TAG_DOWNLOAD): NetworkType {
        val info = workManager.getWorkInfosForUniqueWork("voice-model-download").get().last { tag in it.tags }
        val spec = WorkManagerImpl.getInstance(context).workDatabase.workSpecDao().getWorkSpec(info.id.toString())
        return spec!!.constraints.requiredNetworkType
    }
}

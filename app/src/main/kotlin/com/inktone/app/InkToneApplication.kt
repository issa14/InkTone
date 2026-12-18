package com.inktone.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.inktone.feature.player.system.AppShortcuts
import com.inktone.feature.player.widget.ResumeWidgetSource
import com.inktone.infrastructure.crashreporting.CrashReportingConsentObserver
import com.inktone.infrastructure.database.DatabaseWarmup
import com.inktone.infrastructure.media.PlaybackServiceLauncher
import com.inktone.infrastructure.parser.CoverStorageMigration
import com.inktone.infrastructure.worker.TextDerivedDataRefreshOnStartup
import com.inktone.infrastructure.worker.SearchIndexRebuildOnStartup
import com.inktone.infrastructure.worker.WatchedFolderScanOnStartup
import com.inktone.infrastructure.worker.SyncScheduleObserver
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject

/**
 * Point d'entrée Hilt — assemble le graphe de DI (`data`, `infrastructure`,
 * Tâche 2.6). `Configuration.Provider` (Tâche 6.2) fournit `HiltWorkerFactory`
 * à WorkManager pour qu'`ImportWorker` (`@HiltWorker`) reçoive ses
 * dépendances par injection plutôt que par un constructeur réflexif —
 * l'initialisation par défaut de WorkManager (androidx-startup) est
 * désactivée dans le manifest en conséquence (voir AndroidManifest.xml).
 */
@HiltAndroidApp
class InkToneApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    // Ouverture de la base en parallèle du splash (voir DatabaseWarmup).
    @Inject lateinit var databaseWarmup: DatabaseWarmup

    // K10/ADR-014 — `app` n'a pas le droit de dépendre de `domain`
    // directement (Blueprint §12.4, checkArchitectureRules) : la logique
    // d'observation de `UserPreferences.crashReportingEnabled` (qui
    // référence CrashReporter/PreferencesRepository, des types domain)
    // vit dans `infrastructure/crashreporting`
    // (CrashReportingConsentObserver), `app` ne fait que déclencher [start].
    @Inject lateinit var crashReportingConsentObserver: CrashReportingConsentObserver

    // Lot 11, tâche 11.8 — même raison que crashReportingConsentObserver :
    // reflète UserPreferences.syncAutoEnabled/syncWifiOnly sur
    // SyncScheduler (WorkManager) en continu.
    @Inject lateinit var syncScheduleObserver: SyncScheduleObserver

    // P1 (plan polissage Pareto) — démarre/arrête le service foreground de la
    // notification média selon l'état de la session TTS (PlaybackSession).
    @Inject lateinit var playbackServiceLauncher: PlaybackServiceLauncher

    // Déplace les couvertures de `cacheDir` vers `filesDir` et réécrit
    // les `coverUri` correspondants — opération ponctuelle, idempotente,
    // qui ne fait plus rien une fois l'ancien répertoire vidé (voir
    // CoverStorageMigration). Même raison que ci-dessus de la faire vivre
    // dans `infrastructure` : elle touche `PublicationRepository`, un type
    // domain que `app` n'a pas le droit de connaître (Blueprint §12.4).
    @Inject lateinit var coverStorageMigration: CoverStorageMigration

    // Remet à jour en tâche de fond index, longueurs et ancrage des positions
    // après une évolution du parseur ou de l'index. Idempotent et sans effet
    // quand tout est à jour : seules les versions enregistrées en base sont lues.
    @Inject lateinit var textDerivedDataRefreshOnStartup: TextDerivedDataRefreshOnStartup

    // Reconstruction de l'index de recherche après MIGRATION_43_44 (lot Stockage allégé) ;
    // sans reconstruction en attente, le travail se termine aussitôt.
    @Inject lateinit var searchIndexRebuildOnStartup: SearchIndexRebuildOnStartup
    @Inject lateinit var watchedFolderScanOnStartup: WatchedFolderScanOnStartup

    // Raccourcis de l'icône « Reprendre » et « Écouter », suivant le livre de reprise.
    @Inject lateinit var appShortcuts: AppShortcuts

    // Redessine le widget « Reprendre » quand la narration ou le livre de reprise change.
    @Inject lateinit var resumeWidgetSource: ResumeWidgetSource

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        databaseWarmup.start(CoroutineScope(SupervisorJob() + Dispatchers.IO))

        // Observation continue, pas un chargement ponctuel au démarrage :
        // un changement du toggle dans les Réglages
        // (SettingsIntent.SetCrashReportingEnabled) doit prendre effet
        // immédiatement, sans redémarrage de l'app. La méta-donnée
        // manifest (firebase_crashlytics_collection_enabled=false)
        // couvre la fenêtre avant ce onCreate ; cette collecte reste
        // désactivée par défaut avec NoOpCrashReporter (le cas sans
        // google-services.json) et n'a alors aucun effet réel.
        crashReportingConsentObserver.start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        syncScheduleObserver.start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        playbackServiceLauncher.start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        coverStorageMigration.start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        textDerivedDataRefreshOnStartup.start()
        searchIndexRebuildOnStartup.start()
        watchedFolderScanOnStartup.start()
        appShortcuts.start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        resumeWidgetSource.start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    }
}

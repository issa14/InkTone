package com.inktone.infrastructure.worker

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Déclenchement au démarrage de la remise à jour de ce qui dérive du texte
 * des livres : index, longueurs, ancrage des positions (voir
 * [TextDerivedDataRefreshWorker]).
 *
 * Point d'entrée dédié plutôt que [WorkManagerPreAnalysisScheduler]
 * injecté directement : ce dernier implémente un contrat du domaine, que
 * `app` n'a pas le droit de voir, même comme supertype (Blueprint §12.4 —
 * même raison que `CoverStorageMigration`).
 */
@Singleton
class TextDerivedDataRefreshOnStartup @Inject constructor(
    private val scheduler: WorkManagerPreAnalysisScheduler,
) {
    fun start() = scheduler.scheduleRefresh()
}

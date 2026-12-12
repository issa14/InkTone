package com.inktone.domain.service

/**
 * Demande une passe globale de résolution des séries, après une suppression ou un changement
 * de règles. L'implémentation (WorkManager) regroupe les demandes : plusieurs suppressions
 * successives ne déclenchent pas plusieurs passes.
 */
interface SeriesRecomputeScheduler {
    fun schedule()
}

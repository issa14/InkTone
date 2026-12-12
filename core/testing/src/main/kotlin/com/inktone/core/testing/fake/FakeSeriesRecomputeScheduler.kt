package com.inktone.core.testing.fake

import com.inktone.domain.service.SeriesRecomputeScheduler

/** Enregistre les demandes de passe globale sans toucher à WorkManager. */
class FakeSeriesRecomputeScheduler : SeriesRecomputeScheduler {
    var requests: Int = 0
        private set

    override fun schedule() {
        requests++
    }
}

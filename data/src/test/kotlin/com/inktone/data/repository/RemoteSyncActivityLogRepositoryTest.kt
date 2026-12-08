package com.inktone.data.repository

import com.inktone.core.testing.fake.FakeSyncProvider
import com.inktone.data.sync.ACTIVITY_LOG_FILE_NAME
import com.inktone.data.sync.ACTIVITY_LOG_MAX_EVENTS
import com.inktone.domain.model.SyncActivityEvent
import com.inktone.domain.model.SyncActivityEventType
import com.inktone.domain.service.SyncFailureReason
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lot 11, tâche 11.9, point 3 — le journal est plafonné, les plus anciens événements sortent au-delà. */
class RemoteSyncActivityLogRepositoryTest {

    private fun event(id: String, occurredAt: Long) =
        SyncActivityEvent(id, SyncActivityEventType.SUCCESS, occurredAt)

    @Test
    fun appendEvent_place_le_plus_recent_en_tete() = runTest {
        val repository = RemoteSyncActivityLogRepository(FakeSyncProvider())

        repository.appendEvent(event("e1", 100L))
        repository.appendEvent(event("e2", 200L))

        val events = repository.listEvents()
        assertEquals(listOf("e2", "e1"), events.map { it.id })
    }

    @Test
    fun appendEvent_plafonne_le_journal_et_expulse_les_plus_anciens() = runTest {
        val repository = RemoteSyncActivityLogRepository(FakeSyncProvider())

        repeat(ACTIVITY_LOG_MAX_EVENTS + 5) { index ->
            repository.appendEvent(event("e$index", occurredAt = index.toLong()))
        }

        val events = repository.listEvents()
        assertEquals(ACTIVITY_LOG_MAX_EVENTS, events.size)
        // Les 5 plus anciens (e0..e4) doivent avoir disparu.
        assertTrue(events.none { it.id == "e0" })
        assertTrue(events.any { it.id == "e${ACTIVITY_LOG_MAX_EVENTS + 4}" })
    }

    @Test
    fun le_motif_et_le_nombre_survivent_a_l_aller_retour_distant() = runTest {
        val repository = RemoteSyncActivityLogRepository(FakeSyncProvider())
        val failure = SyncActivityEvent("f", SyncActivityEventType.NETWORK_FAILURE, 100L, failureReason = SyncFailureReason.QUOTA_EXCEEDED)
        val skipped = SyncActivityEvent("s", SyncActivityEventType.SESSIONS_SKIPPED, 200L, count = 3)

        repository.appendEvent(failure)
        repository.appendEvent(skipped)

        assertEquals(listOf(skipped, failure), repository.listEvents())
    }

    @Test
    fun un_evenement_d_une_version_anterieure_se_lit_sans_sa_phrase() = runTest {
        val provider = FakeSyncProvider()
        provider.upload(
            ACTIVITY_LOG_FILE_NAME,
            """{"events":[{"id":"old","type":"NETWORK_FAILURE","message":"Erreur réseau","occurredAt":5}]}""".encodeToByteArray(),
        )

        val events = RemoteSyncActivityLogRepository(provider).listEvents()

        assertEquals(listOf(SyncActivityEvent("old", SyncActivityEventType.NETWORK_FAILURE, 5L)), events)
    }
}

package com.inktone.feature.sync

import com.inktone.core.ui.UiText
import com.inktone.domain.model.SyncActivityEvent
import com.inktone.domain.model.SyncActivityEventType
import com.inktone.domain.service.SyncFailureReason
import org.junit.Assert.assertEquals
import org.junit.Test

/** Le journal partagé ne porte que des types : chaque appareil en tire le texte de sa langue. */
class SyncActivityTextTest {

    @Test
    fun un_echec_est_nomme_d_apres_son_motif() {
        val event = SyncActivityEvent("e", SyncActivityEventType.NETWORK_FAILURE, 0L, failureReason = SyncFailureReason.QUOTA_EXCEEDED)
        assertEquals(UiText(R.string.sync_event_failed_quota), activityText(event))
    }

    @Test
    fun un_echec_sans_motif_d_une_version_anterieure_reste_un_echec() {
        val event = SyncActivityEvent("e", SyncActivityEventType.NETWORK_FAILURE, 0L)
        assertEquals(UiText(R.string.sync_event_failed), activityText(event))
    }

    @Test
    fun les_sessions_ignorees_sont_comptees() {
        val event = SyncActivityEvent("e", SyncActivityEventType.SESSIONS_SKIPPED, 0L, count = 3)
        assertEquals(UiText.Plural(R.plurals.sync_event_sessions_skipped, 3), activityText(event))
    }
}

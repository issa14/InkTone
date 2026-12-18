package com.inktone.feature.player.system

import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.domain.service.PlaybackMetadata
import com.inktone.domain.service.PlaybackSessionState
import org.junit.Assert.assertEquals
import org.junit.Test

/** Commandes de narration venues de hors de l'app : raccourci, widget, tuile. */
class ExternalNarrationTest {

    private val session = FakePlaybackSession()

    private fun narrating(publicationId: String, state: PlaybackSessionState) {
        session.metadataFlow.value = PlaybackMetadata(publicationId = publicationId, title = "Titre")
        session.sessionStateFlow.value = state
    }

    @Test
    fun ecouter_sans_session_demarre_le_livre() {
        session.listenTo("pub-1")
        assertEquals(listOf("pub-1"), session.startedNarrations)
    }

    @Test
    fun ecouter_le_livre_en_pause_le_reprend_sans_redemarrer() {
        narrating("pub-1", PlaybackSessionState.PAUSED)
        session.listenTo("pub-1")
        assertEquals(1, session.resumeCount)
        assertEquals(emptyList<String>(), session.startedNarrations)
    }

    @Test
    fun ecouter_le_livre_deja_narre_ne_le_met_jamais_en_pause() {
        narrating("pub-1", PlaybackSessionState.PLAYING)
        session.listenTo("pub-1")
        assertEquals(0, session.pauseCount)
        assertEquals(0, session.togglePlayPauseCount)
        assertEquals(emptyList<String>(), session.startedNarrations)
    }

    @Test
    fun ecouter_un_autre_livre_que_celui_narre_le_demarre() {
        narrating("pub-2", PlaybackSessionState.PLAYING)
        session.listenTo("pub-1")
        assertEquals(listOf("pub-1"), session.startedNarrations)
    }

    @Test
    fun basculer_met_en_pause_la_narration_en_cours_quel_que_soit_son_livre() {
        narrating("pub-2", PlaybackSessionState.PLAYING)
        session.toggleFromOutside("pub-1")
        assertEquals(1, session.pauseCount)
        assertEquals(emptyList<String>(), session.startedNarrations)
    }

    @Test
    fun basculer_reprend_une_pause() {
        narrating("pub-2", PlaybackSessionState.PAUSED)
        session.toggleFromOutside("pub-1")
        assertEquals(1, session.resumeCount)
    }

    @Test
    fun basculer_sans_narration_demarre_le_livre_de_reprise() {
        session.toggleFromOutside("pub-1")
        assertEquals(listOf("pub-1"), session.startedNarrations)
    }

    @Test
    fun basculer_sans_narration_ni_livre_de_reprise_ne_fait_rien() {
        session.toggleFromOutside(null)
        assertEquals(emptyList<String>(), session.startedNarrations)
    }
}

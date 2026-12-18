package com.inktone.infrastructure.media

import androidx.media3.common.Player
import com.inktone.domain.service.PlaybackSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NarrationPlayerTest {

    @Test
    fun une_pause_reste_prete_pour_garder_la_notification() {
        assertEquals(Player.STATE_READY to false, media3PlaybackOf(PlaybackSessionState.PAUSED))
        assertEquals(Player.STATE_READY to true, media3PlaybackOf(PlaybackSessionState.PLAYING))
        assertEquals(Player.STATE_BUFFERING to true, media3PlaybackOf(PlaybackSessionState.BUFFERING))
    }

    @Test
    fun arret_et_erreur_rendent_la_session_inactive() {
        assertEquals(Player.STATE_IDLE to false, media3PlaybackOf(PlaybackSessionState.IDLE))
        assertEquals(Player.STATE_IDLE to false, media3PlaybackOf(PlaybackSessionState.ERROR))
    }

    @Test
    fun suivant_et_precedent_deplacent_d_une_phrase() {
        assertEquals(1, sentenceStepOf(Player.COMMAND_SEEK_TO_NEXT))
        assertEquals(-1, sentenceStepOf(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertNull(sentenceStepOf(Player.COMMAND_SEEK_TO_DEFAULT_POSITION))
    }
}

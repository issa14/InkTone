package com.inktone.feature.reader

import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NarrationPaceTest {

    private val voice = VoiceProfile(id = "v", engine = TtsEngineId.SHERPA_ONNX, voice = "siwis", language = "fr")

    @Test
    fun `aucun rythme avant quatre phrases`() {
        val pace = NarrationPace()
        repeat(3) { pace.record(voice, 100, 5_000L) }
        assertNull(pace.msPerChar)
        pace.record(voice, 100, 5_000L)
        assertEquals(50.0, pace.msPerChar!!, 0.001)
    }

    @Test
    fun `le rythme pondere chaque phrase par sa longueur`() {
        val pace = NarrationPace()
        pace.record(voice, 300, 9_000L)
        repeat(3) { pace.record(voice, 100, 5_000L) }
        assertEquals(40.0, pace.msPerChar!!, 0.001)
    }

    @Test
    fun `changer de debit repart d une mesure vide`() {
        val pace = NarrationPace()
        repeat(4) { pace.record(voice, 100, 5_000L) }
        pace.record(voice.copy(speed = 1.5f), 100, 3_000L)
        assertNull(pace.msPerChar)
    }

    @Test
    fun `une phrase vide ou sans duree ne compte pas`() {
        val pace = NarrationPace()
        repeat(4) { pace.record(voice, 0, 5_000L) }
        repeat(4) { pace.record(voice, 100, 0L) }
        assertNull(pace.msPerChar)
    }

    @Test
    fun `le temps restant part de la phrase en cours jusqu a la fin du chapitre`() {
        val sentences = listOf(
            Sentence(0, "a", 0, 100),
            Sentence(1, "b", 101, 301),
            Sentence(2, "c", 302, 402),
        )
        assertEquals(30_000L, remainingNarrationMs(sentences, 1, 100.0))
        assertEquals(40_000L, remainingNarrationMs(sentences, 0, 100.0))
        assertEquals(0L, remainingNarrationMs(sentences, 3, 100.0))
    }

    @Test
    fun `les minutes s arrondissent au-dessus, zero sous la minute`() {
        assertEquals(0L, narrationRemainingMinutes(59_999L))
        assertEquals(1L, narrationRemainingMinutes(60_000L))
        assertEquals(2L, narrationRemainingMinutes(60_001L))
        assertEquals(12L, narrationRemainingMinutes(11 * 60_000L + 1L))
    }
}

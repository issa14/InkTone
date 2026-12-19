package com.inktone.infrastructure.tts

import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.EdgeServiceStatus
import com.inktone.domain.service.EdgeServiceStatusSource
import com.inktone.domain.service.TtsEngineUnreachableException
import com.inktone.domain.service.PlaybackEvent
import com.inktone.domain.service.TtsCapabilities
import com.inktone.domain.service.TtsEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

private class RecordingEngine(
    override val id: TtsEngineId,
    override val capabilities: TtsCapabilities,
    var failWith: Exception? = null,
    private val version: Int = 2,
) : TtsEngine {
    override fun synthesisVersion(voiceProfile: VoiceProfile): Int = version

    var calls = 0
        private set

    override suspend fun synthesize(sentence: Sentence, voiceProfile: VoiceProfile): AudioSegment {
        calls++
        failWith?.let { throw it }
        return AudioSegment(byteArrayOf(1), durationMs = 10L, wordTimestamps = emptyList(), sampleRate = 16000)
    }

    override fun observePlaybackEvents(): Flow<PlaybackEvent> = emptyFlow()
}

class SelectiveTtsEngineTest {

    private val sentence = Sentence(index = 0, text = "Bonjour", startOffset = 0, endOffset = 7)
    private val edgeProfile = VoiceProfile(id = "vp", engine = TtsEngineId.EDGE_TTS, voice = "fr-FR-VivienneNeural", language = "fr-FR")
    private val sherpaProfile = VoiceProfile(id = "vp", engine = TtsEngineId.SHERPA_ONNX, voice = "siwis", language = "fr-FR")

    private val edgeAvailable = EdgeServiceStatusSource { EdgeServiceStatus.AVAILABLE }

    private fun capabilities(id: TtsEngineId) = TtsCapabilities(
        offline = id != TtsEngineId.EDGE_TTS,
        wordTimestamps = true,
        sentenceTimestamps = true,
        languages = listOf("fr"),
        streamingSynthesis = false,
        speedControl = true,
        pitchControl = false,
        modelSizeMb = 0,
        license = "test",
    )

    @Test
    fun route_vers_edge_quand_engine_edge() = runTest {
        val edge = RecordingEngine(TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS))
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        engine.synthesize(sentence, edgeProfile)

        assertEquals(1, edge.calls)
        assertEquals(0, offline.calls)
        assertEquals(TtsEngineId.EDGE_TTS, engine.id)
    }

    @Test
    fun route_vers_offline_quand_engine_sherpa() = runTest {
        val edge = RecordingEngine(TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS))
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        engine.synthesize(sentence, sherpaProfile)

        assertEquals(0, edge.calls)
        assertEquals(1, offline.calls)
        assertEquals(TtsEngineId.SHERPA_ONNX, engine.id)
    }

    @Test
    fun repli_vers_offline_sur_erreur_reseau() = runTest {
        val edge = RecordingEngine(
            TtsEngineId.EDGE_TTS,
            capabilities(TtsEngineId.EDGE_TTS),
            failWith = TtsEngineUnreachableException(UnknownHostException("dns")),
        )
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        engine.synthesize(sentence, edgeProfile)

        assertEquals(1, edge.calls)
        assertEquals(1, offline.calls)
        // id reflète le repli, jamais figé sur Edge
        assertEquals(TtsEngineId.SHERPA_ONNX, engine.id)
    }

    @Test
    fun erreur_permanente_est_remontee_sans_repli() = runTest {
        val edge = RecordingEngine(
            TtsEngineId.EDGE_TTS,
            capabilities(TtsEngineId.EDGE_TTS),
            failWith = IllegalStateException("403"),
        )
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        var threw = false
        try {
            engine.synthesize(sentence, edgeProfile)
        } catch (e: IllegalStateException) {
            threw = true
        }

        assertTrue("l'erreur permanente doit être remontée", threw)
        assertEquals(1, edge.calls)
        assertEquals("pas de repli silencieux sur erreur permanente", 0, offline.calls)
    }

    @Test
    fun ne_selectionne_jamais_edge_sans_engine_edge() = runTest {
        val edge = RecordingEngine(TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS))
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        // ANDROID_NATIVE aussi doit router vers l'offline (jamais Edge par défaut)
        engine.synthesize(sentence, VoiceProfile(id = "vp", engine = TtsEngineId.ANDROID_NATIVE, voice = "fr-fr-default", language = "fr-FR"))

        assertEquals("Edge ne doit jamais être sélectionné implicitement", 0, edge.calls)
        assertEquals(1, offline.calls)
    }

    // Variante play (ADR-035) : un profil Edge hérité se lit hors ligne, marqué comme repli.
    @Test
    fun sans_edge_embarque_un_profil_edge_se_lit_hors_ligne_en_repli() = runTest {
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX), version = 7)
        val engine = SelectiveTtsEngine(null, offline) { error("état d'Edge consulté sans moteur Edge") }

        assertEquals(TtsEngineId.SHERPA_ONNX, engine.synthesize(sentence, edgeProfile).substitutedBy)
        assertEquals(1, offline.calls)
        assertEquals(TtsEngineId.SHERPA_ONNX, engine.id)
        assertEquals(7, engine.synthesisVersion(edgeProfile))
    }

    // Audit UX D76 : un segment de repli ne doit pas passer pour de l'Edge.
    @Test
    fun marque_le_segment_offline_produit_a_la_place_d_edge() = runTest {
        val edge = RecordingEngine(
            TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS), failWith = TtsEngineUnreachableException(UnknownHostException("hors ligne")),
        )
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        assertEquals(TtsEngineId.SHERPA_ONNX, engine.synthesize(sentence, edgeProfile).substitutedBy)
        assertEquals(TtsEngineId.SHERPA_ONNX, engine.synthesize(sentence, edgeProfile).substitutedBy)
    }

    @Test
    fun ne_marque_ni_un_segment_edge_ni_un_segment_offline_demande() = runTest {
        val edge = RecordingEngine(TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS))
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        assertNull(engine.synthesize(sentence, edgeProfile).substitutedBy)
        assertNull(engine.synthesize(sentence, sherpaProfile).substitutedBy)
    }

    @Test
    fun apres_un_repli_edge_reste_ecartee_jusqu_a_la_prochaine_frontiere() = runTest {
        val edge = RecordingEngine(
            TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS), failWith = TtsEngineUnreachableException(UnknownHostException("hors ligne")),
        )
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        engine.synthesize(sentence, edgeProfile)
        // Réseau revenu en cours de chapitre : la voix ne doit pas rebasculer.
        edge.failWith = null
        assertEquals(TtsEngineId.SHERPA_ONNX, engine.synthesize(sentence, edgeProfile).substitutedBy)
        assertEquals("Edge n'est pas resollicitée avant la frontière", 1, edge.calls)
    }

    @Test
    fun une_frontiere_de_narration_redonne_sa_chance_a_edge() = runTest {
        val edge = RecordingEngine(
            TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS), failWith = TtsEngineUnreachableException(UnknownHostException("hors ligne")),
        )
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        engine.synthesize(sentence, edgeProfile)
        edge.failWith = null
        engine.onNarrationBoundary()

        assertNull(engine.synthesize(sentence, edgeProfile).substitutedBy)
        assertEquals(TtsEngineId.EDGE_TTS, engine.id)
    }

    @Test
    fun le_prechauffage_ne_rearme_pas_edge() = runTest {
        val edge = RecordingEngine(
            TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS), failWith = TtsEngineUnreachableException(UnknownHostException("hors ligne")),
        )
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        engine.synthesize(sentence, edgeProfile)
        edge.failWith = null
        engine.warmUp()

        assertEquals(TtsEngineId.SHERPA_ONNX, engine.synthesize(sentence, edgeProfile).substitutedBy)
    }

    @Test
    fun edge_coupee_a_distance_passe_directement_a_l_offline() = runTest {
        val edge = RecordingEngine(TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS))
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        val engine = SelectiveTtsEngine(edge, offline) { EdgeServiceStatus(enabled = false) }

        assertEquals(TtsEngineId.SHERPA_ONNX, engine.synthesize(sentence, edgeProfile).substitutedBy)
        assertEquals("aucune tentative réseau", 0, edge.calls)
    }

    @Test
    fun l_etat_distant_n_est_pas_consulte_hors_edge() = runTest {
        val edge = RecordingEngine(TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS))
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX))
        var consulted = 0
        val engine = SelectiveTtsEngine(edge, offline) { consulted++; EdgeServiceStatus.AVAILABLE }

        engine.synthesize(sentence, sherpaProfile)

        assertEquals(0, consulted)
    }

    @Test
    fun la_version_de_synthese_suit_le_moteur_route() {
        val edge = RecordingEngine(TtsEngineId.EDGE_TTS, capabilities(TtsEngineId.EDGE_TTS), version = 2)
        val offline = RecordingEngine(TtsEngineId.SHERPA_ONNX, capabilities(TtsEngineId.SHERPA_ONNX), version = 3)
        val engine = SelectiveTtsEngine(edge, offline, edgeAvailable)

        assertEquals(2, engine.synthesisVersion(edgeProfile))
        assertEquals(3, engine.synthesisVersion(sherpaProfile))
    }
}

package com.inktone.infrastructure.tts.edge

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.PronunciationRuleApplier
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Capacités déclarées d'Edge TTS confrontées à son comportement réel (§8.4, §8.9),
 * comme `TtsCapabilityConsistencyTest` le fait pour les moteurs hors ligne.
 */
@RunWith(AndroidJUnit4::class)
class EdgeTtsCapabilityTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val text = "Bonjour, ceci est un test de coherence des capacites."
    private val sentence = Sentence(index = 0, text = text, startOffset = 0, endOffset = text.length)

    /**
     * Edge TTS (Lot 14, ADR-024) : `wordTimestamps = true` est prouvé par le
     * spike device (`Path:audio.metadata`) et doit donc produire de vrais
     * `WordTimestamp` à la synthèse — jamais un moteur qui prétend sans
     * fournir. Nécessite le réseau (moteur cloud) ; l'absence de réseau
     * fait échouer le test, ce qui est un signal réel, pas un faux négatif.
     */
    @Test
    fun edge_respecte_sa_capacite_wordTimestamps() {
        val engine = EdgeTtsEngine(
            EdgeTtsClient(OkHttpClient.Builder().build()),
            Mp3Decoder(),
            PronunciationRuleApplier(FakePronunciationRuleRepository()),
            context,
        )
        val voiceProfile = VoiceProfile(id = "vp-edge-fr", engine = TtsEngineId.EDGE_TTS, voice = "fr-FR-VivienneNeural", language = "fr-FR")
        assertTrue("Edge declare wordTimestamps=true (prouve par le spike)", engine.capabilities.wordTimestamps)
        assertTrue("Edge declare offline=false (moteur cloud)", !engine.capabilities.offline)
        runTest {
            val segment = engine.synthesize(sentence, voiceProfile)
            assertTrue("Edge declare wordTimestamps=true mais n'a produit aucun WordTimestamp", segment.wordTimestamps.isNotEmpty())
        }
    }

    /** Lot Lecture anglaise : une voix Edge anglaise lit l'anglais avec ses frontières de mot. */
    @Test
    fun edge_lit_une_voix_anglaise_avec_ses_mots() = runTest {
        val engine = EdgeTtsEngine(
            EdgeTtsClient(OkHttpClient.Builder().build()),
            Mp3Decoder(),
            PronunciationRuleApplier(FakePronunciationRuleRepository()),
            context,
        )
        val english = "Mr. Bennet replied that he had not."
        listOf("en-US-AvaNeural", "en-US-AndrewNeural", "en-GB-SoniaNeural", "en-GB-RyanNeural").forEach { voice ->
            val segment = engine.synthesize(
                Sentence(index = 0, text = english, startOffset = 0, endOffset = english.length),
                VoiceProfile(id = "vp-edge-en", engine = TtsEngineId.EDGE_TTS, voice = voice, language = "en-US"),
            )
            val bennet = segment.wordTimestamps.firstOrNull { it.word == "Bennet" }
            assertTrue("$voice : « Bennet » absent des frontières ${segment.wordTimestamps.map { it.word }}", bennet != null)
            assertTrue("$voice : « Bennet » mal placé", english.startsWith("Bennet", bennet!!.charOffset))
        }
    }
}

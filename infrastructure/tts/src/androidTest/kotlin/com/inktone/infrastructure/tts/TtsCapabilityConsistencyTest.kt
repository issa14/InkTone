package com.inktone.infrastructure.tts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.TtsEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.domain.service.PronunciationRuleApplier
import okhttp3.OkHttpClient
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Vérifie, pour chaque adaptateur `TtsEngine` réel, que la capacité
 * déclarée `wordTimestamps` correspond au comportement observé (§8.4,
 * §8.9) : aucun adaptateur ne prétend une capacité qu'il n'a pas, et
 * aucun n'en fournit une qu'il n'a pas déclarée (jamais de
 * `WordTimestamp` inventé par interpolation, ADR-013).
 */
@RunWith(AndroidJUnit4::class)
class TtsCapabilityConsistencyTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val text = "Bonjour, ceci est un test de coherence des capacites."
    private val sentence = Sentence(index = 0, text = text, startOffset = 0, endOffset = text.length)

    private fun assertCapabilityMatchesBehavior(engine: TtsEngine, voiceProfile: VoiceProfile) = runTest {
        val segment = engine.synthesize(sentence, voiceProfile)
        if (engine.capabilities.wordTimestamps) {
            assertTrue(
                "${engine.id} declare wordTimestamps=true mais n'a produit aucun WordTimestamp",
                segment.wordTimestamps.isNotEmpty(),
            )
        } else {
            assertTrue(
                "${engine.id} declare wordTimestamps=false mais a produit des WordTimestamp - jamais invente par interpolation (ADR-013)",
                segment.wordTimestamps.isEmpty(),
            )
        }
    }

    @Test
    fun palier1_android_natif_respecte_sa_capacite_wordTimestamps() {
        val engine = AndroidNativeTtsEngine(context, PronunciationRuleApplier(FakePronunciationRuleRepository()))
        val voiceProfile = VoiceProfile(id = "vp-native-fr", engine = TtsEngineId.ANDROID_NATIVE, voice = "fr-fr-default", language = "fr-FR")
        assertTrue("Palier 1 declare wordTimestamps=true (Tache 3.1)", engine.capabilities.wordTimestamps)
        assertCapabilityMatchesBehavior(engine, voiceProfile)
    }

    @Test
    fun palier2_sherpa_onnx_respecte_sa_capacite_wordTimestamps() {
        val modelPaths = SherpaOnnxModelPaths(context)
        val stagedVoice = File(context.getExternalFilesDir(null), "vits-piper-fr_FR-upmc-medium")
        if (!modelPaths.isReady && stagedVoice.exists()) {
            stagedVoice.copyRecursively(modelPaths.modelFile.parentFile!!, overwrite = true)
        }
        val ctcModelPaths = CtcModelPaths(context)
        val stagedCtc = File(context.getExternalFilesDir(null), "nemo-ctc-fr-multilang-int8")
        if (!ctcModelPaths.isReady && stagedCtc.exists()) {
            stagedCtc.copyRecursively(ctcModelPaths.modelFile.parentFile!!, overwrite = true)
        }
        assumeTrue(
            "Modele vocal Sherpa-ONNX absent - placer manuellement avant ce test (Tache 5.6 le remplacera)",
            modelPaths.isReady,
        )
        assumeTrue(
            "Modele d'alignement CTC absent - placer manuellement avant ce test (Tache 5.6 le remplacera)",
            ctcModelPaths.isReady,
        )
        val engine = SherpaOnnxTtsEngine(modelPaths, CtcForcedAligner(ctcModelPaths), PronunciationRuleApplier(FakePronunciationRuleRepository()))
        val voiceProfile = VoiceProfile(id = "vp-sherpa-fr", engine = TtsEngineId.SHERPA_ONNX, voice = "jessica", language = "fr-FR")
        assertTrue(
            "Palier 2 declare wordTimestamps=true - Tache 5.2 (alignement CTC) branchee pour de vrai",
            engine.capabilities.wordTimestamps,
        )
        assertCapabilityMatchesBehavior(engine, voiceProfile)
    }

    /**
     * `FallbackTtsEngine` (Tache 5.8, ADR-021) expose `capabilities` de
     * facon DYNAMIQUE - toujours celles du moteur reellement actif
     * (primaire ou replie), jamais figees a la construction (§8.9 : "un
     * moteur ne fait jamais semblant"). Pas de gate sur la presence du
     * modele Kokoro ici, contrairement au test Palier 2 ci-dessus : le
     * comportement a verifier est justement que la coherence capacite/
     * comportement tient DANS LES DEUX CAS - modele present (Palier 2
     * actif) ou absent (repli automatique vers le Palier 1, capabilities
     * qui basculent avec lui, pas de WordTimestamp fantome du palier
     * abandonne).
     */
    @Test
    fun fallback_engine_respecte_sa_capacite_wordTimestamps_quel_que_soit_le_palier_actif() {
        val modelPaths = SherpaOnnxModelPaths(context)
        val stagedVoice = File(context.getExternalFilesDir(null), "vits-piper-fr_FR-upmc-medium")
        if (!modelPaths.isReady && stagedVoice.exists()) {
            stagedVoice.copyRecursively(modelPaths.modelFile.parentFile!!, overwrite = true)
        }
        val ctcModelPaths = CtcModelPaths(context)
        val stagedCtc = File(context.getExternalFilesDir(null), "nemo-ctc-fr-multilang-int8")
        if (!ctcModelPaths.isReady && stagedCtc.exists()) {
            stagedCtc.copyRecursively(ctcModelPaths.modelFile.parentFile!!, overwrite = true)
        }
        val primary = SherpaOnnxTtsEngine(modelPaths, CtcForcedAligner(ctcModelPaths), PronunciationRuleApplier(FakePronunciationRuleRepository()))
        val fallback = AndroidNativeTtsEngine(context, PronunciationRuleApplier(FakePronunciationRuleRepository()))
        val engine = FallbackTtsEngine(primary, fallback)
        val voiceProfile = VoiceProfile(id = "vp-fallback-fr", engine = TtsEngineId.SHERPA_ONNX, voice = "jessica", language = "fr-FR")
        assertCapabilityMatchesBehavior(engine, voiceProfile)
    }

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
        assertCapabilityMatchesBehavior(engine, voiceProfile)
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

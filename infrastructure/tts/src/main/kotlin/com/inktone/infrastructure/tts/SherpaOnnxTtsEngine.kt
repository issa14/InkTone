package com.inktone.infrastructure.tts

import android.util.Log
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.PlaybackEvent
import com.inktone.domain.service.PronunciationRuleApplier
import com.inktone.domain.service.TtsCapabilities
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.service.remapToOriginal
import com.inktone.domain.valueobject.ContentLanguage
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Palier 2 (ADR-021) — qualité vocale neuronale **VITS Piper** : `siwis`
 * medium en français (ADR-031), `kristin` medium en anglais (ADR-030), avec de
 * vrais timestamps mot (alignement forcé CTC, Tâche 5.2 — voir
 * `docs/spikes/PROTOTYPE_ALIGNEMENT_CTC.md`).
 *
 * Le sid est résolu depuis `VoiceProfile.voice` par [SherpaVoice.sidOf] —
 * jamais une constante en dur.
 *
 * **Latence** : sur le V2206, RTF de synthèse ~0,33 pour siwis, premier son
 * ~5,9 s moteur froid (`SPIKE_VOIX_FRANCAISE.md` §4) ; le préchauffage
 * ([warmUp]) sort le chargement du premier appel (budget §11.2).
 *
 * **Prosodie** : durée propre à chaque voix ([SherpaVoice.lengthScale]),
 * `noiseScale = 0.667`, `noiseScaleW = 0.8` (défauts Piper VITS).
 *
 * **Honnêteté `wordTimestamps = true`** : chaque appel réussi à
 * [synthesize] passe par [CtcForcedAligner.align] — jamais un
 * sous-ensemble silencieux (§8.9 : « un moteur ne fait jamais
 * semblant »). Si le modèle CTC n'est pas installé (état transitoire ou
 * échec de son téléchargement), la synthèse reste audible mais renvoie
 * des timestamps **vides** (pas de surlignage, jamais d'interpolation) —
 * dégradation loggée, jamais un crash.
 */
@Singleton
class SherpaOnnxTtsEngine @Inject constructor(
    private val modelPaths: SherpaOnnxModelPaths,
    private val ctcForcedAligner: CtcForcedAligner,
    private val pronunciationRuleApplier: PronunciationRuleApplier,
) : TtsEngine {

    override val id = TtsEngineId.SHERPA_ONNX

    // Une phrase synthétisée sans modèle d'alignement n'a pas de repères par mot :
    // l'arrivée du modèle change la clé de cache pour qu'elle soit resynthétisée.
    override fun synthesisVersion(voiceProfile: VoiceProfile): Int =
        if (ctcForcedAligner.isReady) ALIGNED_SYNTHESIS_VERSION else super.synthesisVersion(voiceProfile)

    override val capabilities = TtsCapabilities(
        offline = true,
        wordTimestamps = true, // CTC branché (voir KDoc — timestamps vides si modèle absent)
        sentenceTimestamps = true,
        languages = listOf("fr", "en"),
        streamingSynthesis = false,
        speedControl = true,
        pitchControl = false, // VITS n'expose que lengthScale (durée/vitesse), pas de hauteur
        modelSizeMb = 67, // archives fp32 siwis (67,1 Mo) et kristin (67,3 Mo)
        license = "Apache-2.0 (sherpa-onnx) + CC-BY-4.0 (siwis, ADR-031) + domaine public (kristin, ADR-030) + CC-BY-4.0 (NeMo CTC)",
    )

    // Un seul modèle vivant à la fois : deux voix VITS chargées doublent la mémoire, et
    // passer d'un livre français à un livre anglais ne coûte qu'un rechargement (~4 s,
    // mesure du palier 3). Le verrou couvre aussi la synthèse, pour qu'un modèle ne soit
    // jamais libéré pendant qu'il génère.
    private val modelLock = Any()
    private var loaded: Pair<SherpaVoice, OfflineTts>? = null

    // internal (pas private) uniquement pour la mesure de latence en test
    // (SherpaOnnxTtsEngineLatencyTest) : voix française.
    internal val tts: OfflineTts get() = synchronized(modelLock) { modelFor(SherpaVoice.FRENCH_SIWIS) }

    /** Modèle de [voice], chargé à la place du précédent s'il le faut. Appelé sous [modelLock]. */
    private fun modelFor(voice: SherpaVoice): OfflineTts {
        loaded?.let { (current, model) -> if (current == voice) return model }
        val files = modelPaths.filesFor(voice)
        check(files.isReady) { "Modele vocal Sherpa-ONNX absent (${files.dir}) - telechargement non encore effectue" }
        loaded?.second?.release()
        loaded = null
        return OfflineTts(
            assetManager = null,
            config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = files.modelFile.absolutePath,
                        tokens = files.tokensFile.absolutePath,
                        dataDir = files.espeakDataDir.absolutePath,
                        lexicon = "", // phonémiseur espeak-ng (pas de lexicon dans les archives Piper)
                        dictDir = "",
                        noiseScale = PROSODY_NOISE_SCALE,
                        noiseScaleW = PROSODY_NOISE_SCALE_W,
                        lengthScale = voice.lengthScale,
                    ),
                    // 4 cœurs performants mesurés sur ce device (Snapdragon
                    // 680 / V2206) — même réglage que Phase 5, conservé.
                    numThreads = 4,
                    provider = "cpu",
                    debug = false,
                ),
                ruleFsts = "", // pas de règle .fst pour ces modèles
                ruleFars = "",
                maxNumSentences = 1,
                silenceScale = 1.0f,
            ),
        ).also { loaded = voice to it }
    }

    override suspend fun synthesize(sentence: Sentence, voiceProfile: VoiceProfile): AudioSegment =
        withContext(Dispatchers.Default) {
            // Applique AVANT la synthese (Tache 8.3), meme point d'integration
            // que AndroidNativeTtsEngine — reste reversible sans reimport.
            val appliedText = pronunciationRuleApplier.apply(sentence.text)

            val voice = SherpaVoice.of(voiceProfile.voice)
            val generated = synchronized(modelLock) {
                modelFor(voice).generate(
                    text = appliedText.substitutedText,
                    sid = voice.sidOf(voiceProfile.voice),
                    speed = voiceProfile.speed,
                )
            }

            // Alignement force CTC sur l'audio REELLEMENT produit — le
            // resampling (22050 Hz upmc -> 16 kHz CTC) est fait a
            // l'interieur de CtcForcedAligner.align() a partir du sampleRate
            // reel rapporte par le moteur, jamais suppose. Les WordTimestamp
            // sont ensuite remappes sur sentence.text (texte affiche), jamais
            // sur le texte substitue envoye au moteur.
            val wordTimestamps = if (ctcForcedAligner.isReady) {
                ctcForcedAligner.align(
                    audioSamples = generated.samples,
                    sampleRate = generated.sampleRate,
                    referenceText = appliedText.substitutedText,
                ).map { it.remapToOriginal(appliedText) }
            } else {
                // Degradation honnete et loggee : voix audible, pas de
                // surlignage — jamais d'interpolation (voir KDoc).
                Log.w(TAG, "Modele CTC absent : surlignage mot a mot desactive pour cette phrase")
                emptyList()
            }

            AudioSegment(
                audioData = floatSamplesToPcm16(generated.samples),
                durationMs = (generated.samples.size.toLong() * 1000L) / generated.sampleRate,
                wordTimestamps = wordTimestamps,
                sampleRate = generated.sampleRate,
            )
        }

    /**
     * Lot 20 — préchauffe le moteur (chargement du modèle ONNX TTS + session
     * d'alignement CTC) hors du premier appel : le premier usage après
     * téléchargement — ou à l'ouverture du Reader dans un process neuf —
     * ne paie pas le chargement froid (~10-20 s mesuré sur V2206), qui
     * dépassait le timeout de synthèse de l'ordonnanceur (budget §11.2
     * « tap → premier audio ≤ 1 500 ms »). Sans effet si le modèle n'est
     * pas prêt (repli voix système assumé, FallbackTtsEngine).
     */
    override fun warmUp(language: ContentLanguage) {
        val voice = SherpaVoice.forLanguage(language) ?: SherpaVoice.FRENCH_SIWIS
        if (!modelPaths.filesFor(voice).isReady) return
        // Préchauffage = optimisation, jamais une condition : un modèle
        // présent mais illisible (fichier tronqué, version incompatible) fait
        // lever l'initialisation. Elle remontait dans la coroutine du Lecteur
        // (`viewModelScope.launch`), sans gestionnaire. L'échec réel sera
        // signalé à la première synthèse, où le repli vers la voix système
        // le prend en charge (FallbackTtsEngine).
        try {
            synchronized(modelLock) { modelFor(voice) }
            ctcForcedAligner.warmUp()
        } catch (e: Exception) {
            Log.w(TAG, "Prechauffage impossible, modele illisible : ${e.message}", e)
        }
    }

    override fun observePlaybackEvents(): Flow<PlaybackEvent> = callbackFlow { awaitClose { } }

    private companion object {
        const val TAG = "SherpaOnnxTtsEngine"

        const val ALIGNED_SYNTHESIS_VERSION = 3

        // Prosaïdie Piper VITS (defauts) ; la durée est propre à chaque voix (SherpaVoice).
        const val PROSODY_NOISE_SCALE = 0.667f
        const val PROSODY_NOISE_SCALE_W = 0.8f
    }
}

/**
 * PCM16 signé, little-endian — format attendu par `AudioSegment.audioData`
 * (Tâche 1.7/3.8, `AudioSegmentPlayer`). `GeneratedAudio.samples` est un
 * `FloatArray` normalisé [-1, 1] (API Sherpa-ONNX, Tâche 5.1.0) — jamais
 * du PCM16 brut malgré ce qu'un contrat unique pourrait laisser supposer
 * entre moteurs ; la conversion est donc explicite ici, pas silencieuse.
 */
internal fun floatSamplesToPcm16(samples: FloatArray): ByteArray {
    val out = ByteArray(samples.size * 2)
    for (i in samples.indices) {
        val clamped = samples[i].coerceIn(-1f, 1f)
        val value = (clamped * Short.MAX_VALUE).roundToInt().toShort()
        out[i * 2] = (value.toInt() and 0xFF).toByte()
        out[i * 2 + 1] = ((value.toInt() shr 8) and 0xFF).toByte()
    }
    return out
}

package com.inktone.infrastructure.tts

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spike du Lot Lecture anglaise, palier 0 (`SPIKE_VOIX_ANGLAISE.md`) : RTF et
 * latence du premier son des voix anglaises finalistes sur le V2206, avec la
 * voix française `upmc` comme étalon et le même alignement CTC que l'app.
 *
 * Les voix sont déposées à la main par `adb push` dans
 * `<externalFilesDir>/spike-en/<voix>/` ; une voix absente est ignorée.
 * Une voix par lancement : `am instrument -e voice <dossier de la voix>`.
 */
@RunWith(AndroidJUnit4::class)
class EnglishVoiceSpikeTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val root = File(context.getExternalFilesDir(null), "spike-en")

    @Test
    fun mesure_voix_anglaises() {
        val ctcPaths = CtcModelPaths(context)
        if (!ctcPaths.isReady) {
            File(context.getExternalFilesDir(null), "nemo-ctc-fr-multilang-int8")
                .takeIf { it.exists() }?.copyRecursively(ctcPaths.dir, overwrite = true)
        }
        val aligner = CtcForcedAligner(ctcPaths).takeIf { ctcPaths.isReady }
        Log.i(TAG, "[SPIKE] alignement CTC ${if (aligner != null) "actif" else "ABSENT"}")
        // Charge la session CTC hors mesure, comme le préchauffage de l'app.
        aligner?.warmUp()

        val voices = listOf(
            Triple("vits-piper-fr_FR-upmc-medium", "fr_FR-upmc-medium.onnx", FRENCH),
            Triple("vits-piper-en_US-kristin-medium", "en_US-kristin-medium.onnx", ENGLISH),
            Triple("vits-piper-en_US-ljspeech-medium", "en_US-ljspeech-medium.onnx", ENGLISH),
            Triple("vits-piper-en_US-kristin-medium-int8", "en_US-kristin-medium.onnx", ENGLISH),
            Triple("vits-piper-en_US-ljspeech-medium-int8", "en_US-ljspeech-medium.onnx", ENGLISH),
            // Spike des voix françaises (ADR-031) : siwis medium, convertie pour sherpa.
            Triple("vits-piper-fr_FR-siwis-medium", "fr_FR-siwis-medium.onnx", FRENCH),
        )
        // Une voix par processus (argument « voice ») : enchaîner plusieurs
        // moteurs sherpa-onnx dans un même processus le fait planter au 3e.
        val only = InstrumentationRegistry.getArguments().getString("voice")
        var measured = 0
        for ((dirName, onnx, sentences) in voices.filter { only == null || it.first == only }) {
            val dir = File(root, dirName)
            if (!File(dir, onnx).exists()) {
                Log.i(TAG, "[SPIKE] $dirName absente, ignorée")
                continue
            }
            measure(dirName, dir, onnx, sentences, aligner)
            measured++
        }
        assumeTrue("Aucune voix déposée dans $root", measured > 0)
    }

    private fun measure(name: String, dir: File, onnx: String, sentences: List<String>, aligner: CtcForcedAligner?) {
        val tLoad = System.nanoTime()
        val tts = OfflineTts(
            assetManager = null,
            config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = File(dir, onnx).absolutePath,
                        tokens = File(dir, "tokens.txt").absolutePath,
                        dataDir = File(dir, "espeak-ng-data").absolutePath,
                        lexicon = "",
                        dictDir = "",
                        noiseScale = 0.667f, // prosodie de SherpaOnnxTtsEngine
                        noiseScaleW = 0.8f,
                        lengthScale = 1.08f,
                    ),
                    numThreads = 4,
                    provider = "cpu",
                    debug = false,
                ),
                ruleFsts = "",
                ruleFars = "",
                maxNumSentences = 1,
                silenceScale = 1.0f,
            ),
        )
        val loadMs = ms(tLoad)

        // Premier son : première phrase, moteur froid, synthèse + alignement.
        val tFirst = System.nanoTime()
        val first = tts.generate(text = sentences[0], sid = 0, speed = 1.0f)
        aligner?.align(first.samples, first.sampleRate, sentences[0])
        val firstMs = ms(tFirst)

        var synthMs = 0.0
        var alignMs = 0.0
        var audioS = 0.0
        var words = 0
        repeat(2) { pass ->
            for (s in sentences) {
                val t0 = System.nanoTime()
                val audio = tts.generate(text = s, sid = 0, speed = 1.0f)
                val t1 = System.nanoTime()
                val aligned = aligner?.align(audio.samples, audio.sampleRate, s).orEmpty()
                val t2 = System.nanoTime()
                if (pass == 1) {
                    synthMs += (t1 - t0) / 1e6
                    alignMs += (t2 - t1) / 1e6
                    audioS += audio.samples.size.toDouble() / audio.sampleRate
                    words += aligned.size
                }
            }
        }
        tts.release()
        Log.i(
            TAG,
            "[SPIKE] $name chargement_ms=${"%.0f".format(loadMs)} premier_son_ms=${"%.0f".format(firstMs)} " +
                "audio_s=${"%.1f".format(audioS)} rtf_synthese=${"%.3f".format(synthMs / 1000 / audioS)} " +
                "rtf_alignement=${"%.3f".format(alignMs / 1000 / audioS)} mots_alignes=$words",
        )
    }

    /**
     * Palier 3 : un lecteur qui alterne livre français et livre anglais charge et libère
     * les deux modèles à répétition. L'argument « switch » choisit la stratégie :
     * `release` (un seul modèle vivant) ou `keep` (les deux gardés en mémoire).
     */
    @Test
    fun bascule_francais_anglais() {
        val mode = InstrumentationRegistry.getArguments().getString("switch") ?: return
        val voices = listOf(
            File(root, "vits-piper-fr_FR-upmc-medium") to "fr_FR-upmc-medium.onnx",
            File(root, "vits-piper-en_US-kristin-medium") to "en_US-kristin-medium.onnx",
        )
        assumeTrue("Voix absentes de $root", voices.all { (dir, onnx) -> File(dir, onnx).exists() })
        // L'aligneur CTC reste chargé dans l'app pendant toute la narration : même situation ici.
        val ctcPaths = CtcModelPaths(context)
        if (!ctcPaths.isReady) {
            File(context.getExternalFilesDir(null), "nemo-ctc-fr-multilang-int8")
                .takeIf { it.exists() }?.copyRecursively(ctcPaths.dir, overwrite = true)
        }
        val aligner = CtcForcedAligner(ctcPaths).takeIf { ctcPaths.isReady }?.also { it.warmUp() }
        val alive = mutableMapOf<Int, OfflineTts>()
        repeat(SWITCHES) { round ->
            val which = round % 2
            val t0 = System.nanoTime()
            val tts = alive[which] ?: load(voices[which].first, voices[which].second).also {
                if (mode == "keep") alive[which] = it
            }
            val text = if (which == 0) FRENCH[1] else ENGLISH[2]
            val audio = tts.generate(text = text, sid = 0, speed = 1.0f)
            aligner?.align(audio.samples, audio.sampleRate, text)
            Log.i(TAG, "[SWITCH] mode=$mode tour=$round voix=$which ms=${"%.0f".format(ms(t0))} echantillons=${audio.samples.size}")
            if (mode == "release") tts.release()
        }
        alive.values.forEach { it.release() }
        Log.i(TAG, "[SWITCH] mode=$mode termine sans plantage apres $SWITCHES bascules")
    }

    private fun load(dir: File, onnx: String) = OfflineTts(
        assetManager = null,
        config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = File(dir, onnx).absolutePath,
                    tokens = File(dir, "tokens.txt").absolutePath,
                    dataDir = File(dir, "espeak-ng-data").absolutePath,
                    lexicon = "",
                    dictDir = "",
                ),
                numThreads = 4,
                provider = "cpu",
                debug = false,
            ),
            maxNumSentences = 1,
        ),
    )

    private fun ms(start: Long) = (System.nanoTime() - start) / 1e6

    private companion object {
        const val TAG = "EnglishVoiceSpikeTest"
        const val SWITCHES = 8

        val ENGLISH = listOf(
            "It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife.",
            "“My dear Mr. Bennet,” said his lady to him one day, “have you heard that Netherfield Park is let at last?”",
            "Mr. Bennet replied that he had not.",
            "“I don’t know, and I can’t say I’m sorry; it’s none of my business,” she said.",
            "It was the best of times, it was the worst of times, it was the age of wisdom, it was the age of foolishness.",
            "In 1859, Dr. Manette had spent eighteen years in the Bastille, and his daughter was 17 when she first saw him.",
        )

        val FRENCH = listOf(
            "Ce que je vous disais tout à l’heure, c’est que M. Madeleine était arrivé à Montreuil-sur-Mer en 1815.",
            "Il était entré dans la ville par un soir de décembre, sac au dos et bâton à la main.",
            "« Je ne sais pas, dit-elle, et je n’en suis pas fâchée ; ce n’est pas mon affaire. »",
            "C’était le meilleur et le pire des temps, le siècle de la sagesse et celui de la folie.",
        )
    }
}

package com.inktone.infrastructure.tts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.PronunciationRuleApplier
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Lot Lecture anglaise, palier 3 : le moteur alterne la voix française et la voix
 * anglaise, un seul modèle chargé à la fois, sans planter (spike §2.2), et chaque
 * voix lit sa langue avec ses mots alignés. Voix et modèle CTC déposés par
 * `adb push` dans `<externalFilesDir>/` puis copiés ici.
 */
@RunWith(AndroidJUnit4::class)
class SherpaOnnxLanguageSwitchTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun alterne_francais_et_anglais_sans_planter() = runBlocking {
        val paths = SherpaOnnxModelPaths(context)
        SherpaVoice.entries.forEach { voice ->
            val files = paths.filesFor(voice)
            val staged = File(context.getExternalFilesDir(null), voice.dirName)
            if (!files.isReady && staged.exists()) {
                staged.copyRecursively(files.dir, overwrite = true)
                InstallMarker.write(files.dir, voice.archiveSha256)
            }
        }
        val ctcPaths = CtcModelPaths(context)
        val stagedCtc = File(context.getExternalFilesDir(null), "nemo-ctc-fr-multilang-int8")
        if (!ctcPaths.isReady && stagedCtc.exists()) stagedCtc.copyRecursively(ctcPaths.dir, overwrite = true)
        assumeTrue("Voix ou modèle CTC absents", SherpaVoice.entries.all { paths.filesFor(it).isReady } && ctcPaths.isReady)

        val engine = SherpaOnnxTtsEngine(paths, CtcForcedAligner(ctcPaths), PronunciationRuleApplier(FakePronunciationRuleRepository()))
        engine.warmUp(ContentLanguage.ENGLISH)
        val french = "Il était entré dans la ville par un soir de décembre."
        val english = "Mr. Bennet replied that he had not."
        repeat(SWITCHES) { round ->
            val (text, voice, language) = if (round % 2 == 0) {
                Triple(english, "kristin", "en-US")
            } else {
                Triple(french, if (round % 4 == 1) "jessica" else "pierre", "fr-FR")
            }
            val segment = engine.synthesize(
                Sentence(index = 0, text = text, startOffset = 0, endOffset = text.length),
                VoiceProfile(id = "vp-$voice", engine = TtsEngineId.SHERPA_ONNX, voice = voice, language = language),
            )
            assertTrue("tour $round ($voice) : aucun audio", segment.durationMs > 500)
            val words = segment.wordTimestamps.map { it.word }
            assertTrue("tour $round ($voice) : mots non alignés $words", words.size >= text.split(' ').size - 2)
        }
    }

    /**
     * Palier 4 : chaque mot aligné d'une phrase anglaise pointe sur le texte affiché, contractions
     * à apostrophe typographique et guillemets compris ; seuls les nombres en chiffres manquent.
     */
    @Test
    fun aligne_les_mots_anglais_sur_le_texte_affiche() = runBlocking {
        val engine = readyEngine()
        val sentences = listOf(
            "“I don’t know, and I can’t say I’m sorry; it’s none of my business,” she said.",
            "“My dear Mr. Bennet,” said his lady to him one day, “have you heard that Netherfield Park is let at last?”",
            "Mr. Bennet replied that he hadn't.",
        )
        for (text in sentences) {
            val segment = engine.synthesize(
                Sentence(index = 0, text = text, startOffset = 0, endOffset = text.length),
                VoiceProfile(id = "vp-kristin", engine = TtsEngineId.SHERPA_ONNX, voice = "kristin", language = "en-US"),
            )
            val words = segment.wordTimestamps
            val expected = Regex("[\\p{L}’']+").findAll(text).map { it.value }.toList()
            words.forEach { w ->
                assertTrue("« ${w.word} » ne tombe pas sur le texte affiché : $text",
                    text.regionMatches(w.charOffset, w.word, 0, w.word.length, ignoreCase = true))
            }
            assertTrue("$text : ${words.map { it.word }} au lieu de $expected", words.size >= expected.size - 1)
            listOf("don’t", "can’t", "I’m", "it’s", "hadn't").filter { it in text }.forEach { contraction ->
                assertTrue("$contraction absent de ${words.map { it.word }}", words.any { it.word.equals(contraction, ignoreCase = true) })
            }
        }
    }

    private fun readyEngine(): SherpaOnnxTtsEngine {
        val paths = SherpaOnnxModelPaths(context)
        val ctcPaths = CtcModelPaths(context)
        assumeTrue("Voix ou modèle CTC absents", paths.filesFor(SherpaVoice.ENGLISH_KRISTIN).isReady && ctcPaths.isReady)
        return SherpaOnnxTtsEngine(paths, CtcForcedAligner(ctcPaths), PronunciationRuleApplier(FakePronunciationRuleRepository()))
    }

    private companion object {
        const val SWITCHES = 8
    }
}

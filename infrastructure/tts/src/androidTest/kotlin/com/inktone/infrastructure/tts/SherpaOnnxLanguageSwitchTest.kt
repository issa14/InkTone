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

    private companion object {
        const val SWITCHES = 8
    }
}

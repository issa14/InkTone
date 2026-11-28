package com.inktone.feature.reader

import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.PlaybackEvent
import com.inktone.domain.service.TtsCapabilities
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Repli Edge → hors ligne : une fois un segment de repli livré, aucun segment
 * Edge ne le suit dans le même passage, même produit en parallèle avant le repli.
 */
class PlaybackOrchestratorEdgeFallbackTest {

    /**
     * Imite `SelectiveTtsEngine` : la phrase 1 n'échoue qu'une fois les phrases 0 et 2 réussies sur Edge
     * (les synthèses parallèles tournent sur plusieurs threads, sans ordre garanti).
     */
    private class RacingEdgeEngine : TtsEngine {
        override val id = TtsEngineId.EDGE_TTS
        override val capabilities = TtsCapabilities(
            offline = false, wordTimestamps = false, sentenceTimestamps = false, languages = listOf("fr-FR"),
            streamingSynthesis = false, speedControl = false, pitchControl = false, modelSizeMb = 0, license = "test",
        )

        @Volatile
        var edgeFailed = false
        val boundaries = CopyOnWriteArrayList<Unit>()
        private val sentence0Done = CompletableDeferred<Unit>()
        private val sentence2Done = CompletableDeferred<Unit>()

        override suspend fun synthesize(sentence: Sentence, voiceProfile: VoiceProfile): AudioSegment {
            if (edgeFailed) return offline()
            return when (sentence.index) {
                0 -> edge().also { sentence0Done.complete(Unit) }
                1 -> {
                    sentence0Done.await()
                    sentence2Done.await()
                    edgeFailed = true
                    offline()
                }
                2 -> edge().also { sentence2Done.complete(Unit) }
                else -> edge()
            }
        }

        override fun onNarrationBoundary() {
            boundaries.add(Unit)
            edgeFailed = false
        }

        override fun observePlaybackEvents(): Flow<PlaybackEvent> = emptyFlow()

        private fun edge() = AudioSegment(byteArrayOf(EDGE, EDGE), durationMs = 10L, wordTimestamps = emptyList(), sampleRate = 22_050)
        private fun offline() = AudioSegment(byteArrayOf(OFFLINE, OFFLINE), durationMs = 10L, wordTimestamps = emptyList(), sampleRate = 22_050)
            .substitutedBy(TtsEngineId.SHERPA_ONNX)
    }

    @Test
    fun aucun_segment_edge_ne_suit_un_segment_de_repli() = runBlocking {
        val engine = RacingEdgeEngine()
        val player = FakeAudioPlayer()
        val orchestrator = PlaybackOrchestrator(
            ttsEngine = engine,
            audioPlayer = player,
            updateReadingState = UpdateReadingStateUseCase(FakeReadingStateRepository()),
            getReadingState = GetReadingStateUseCase(FakeReadingStateRepository()),
            chapterParser = FakeChapterParser(),
            publicationRepository = FakePublicationRepository(),
            publicationParser = FakePublicationParser(),
            preferencesRepository = FakePreferencesRepository(),
            voiceProfileRepository = FakeVoiceProfileRepository(),
            ttsSegmentCache = FakeTtsSegmentCache(),
            pronunciationRuleRepository = FakePronunciationRuleRepository(),
        )
        val sentences = (0 until 5).map { Sentence(index = it, text = "Phrase $it.", startOffset = it * 20, endOffset = it * 20 + 9) }
        try {
            orchestrator.play(
                sentences = sentences,
                voiceProfile = VoiceProfile(id = "vp", engine = TtsEngineId.EDGE_TTS, voice = "fr-FR-VivienneNeural", language = "fr-FR"),
                startFrom = 0,
                publicationId = "pub",
                chapterIndex = 0,
                resourceHref = "ch0.xhtml",
            )

            // Les silences entre phrases sont des zéros : seuls les segments voisés comptent.
            fun voiced() = player.enqueued.mapNotNull { it.audioData.firstOrNull()?.takeIf { b -> b == EDGE || b == OFFLINE } }
            withTimeout(10_000) {
                while (voiced().size < sentences.size) kotlinx.coroutines.delay(10)
            }

            assertEquals(listOf(EDGE, OFFLINE, OFFLINE, OFFLINE, OFFLINE), voiced())
            assertEquals("play() est une frontière de narration", 1, engine.boundaries.size)
        } finally {
            orchestrator.stop()
        }
    }

    private companion object {
        const val EDGE: Byte = 1
        const val OFFLINE: Byte = 2
    }
}

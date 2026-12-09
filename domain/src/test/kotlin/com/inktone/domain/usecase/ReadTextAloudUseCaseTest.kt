package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakeTtsEngine
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.core.testing.fake.RecordingAudioPlayer
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReadTextAloudUseCaseTest {

    private class RecordingTtsEngine(private val gate: CompletableDeferred<Unit>? = null) : TtsEngine by FakeTtsEngine() {
        val spoken = mutableListOf<String>()
        override suspend fun synthesize(sentence: Sentence, voiceProfile: VoiceProfile): AudioSegment {
            gate?.await()
            spoken += sentence.text
            return AudioSegment(ByteArray(0), durationMs = 10, wordTimestamps = emptyList(), sampleRate = 24_000)
        }
    }

    @Test
    fun chaque_phrase_est_synthetisee_et_jouee_dans_l_ordre_apres_la_narration_suspendue() = runTest {
        val engine = RecordingTtsEngine()
        val player = RecordingAudioPlayer()
        val session = FakePlaybackSession()
        val useCase = ReadTextAloudUseCase(
            engine, player, session, FakeVoiceProfileRepository(), FakePreferencesRepository(),
            StandardTestDispatcher(testScheduler),
        )

        useCase(listOf("Titre.", "Première phrase. Deuxième phrase.", "  "), ContentLanguage.FRENCH)

        assertEquals(listOf("Titre.", "Première phrase.", "Deuxième phrase."), engine.spoken)
        assertEquals(3, player.played.size)
        assertEquals(24_000, player.sampleRate)
        assertEquals(1, session.pauseForOtherAudioCount)
        assertEquals(listOf("play", "stop"), player.events)
    }

    @Test
    fun l_annulation_arrete_le_lecteur() = runTest {
        val gate = CompletableDeferred<Unit>()
        val player = RecordingAudioPlayer()
        val useCase = ReadTextAloudUseCase(
            RecordingTtsEngine(gate), player, FakePlaybackSession(), FakeVoiceProfileRepository(),
            FakePreferencesRepository(), StandardTestDispatcher(testScheduler),
        )

        val job = launch { useCase(listOf("Une phrase."), ContentLanguage.FRENCH) }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()

        assertTrue(player.events.contains("stop"))
    }
}

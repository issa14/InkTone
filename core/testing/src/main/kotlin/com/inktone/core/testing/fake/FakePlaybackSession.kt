package com.inktone.core.testing.fake

import com.inktone.domain.model.SleepTimerState
import com.inktone.domain.service.NarrationProgress
import com.inktone.domain.service.PlaybackMetadata
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.PlaybackSessionState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Session de lecture TTS de test — flux mutables, commandes enregistrées.
 *
 * Les états sont pilotés par le test (`sessionStateFlow`, `metadataFlow`) et
 * les commandes seulement mémorisées : ce fake ne simule aucune synthèse, il
 * sert à vérifier QUI a été appelé et avec quoi.
 */
class FakePlaybackSession : PlaybackSession {

    val sessionStateFlow = MutableStateFlow(PlaybackSessionState.IDLE)
    val isPlayingFlow = MutableStateFlow(false)
    val currentSentenceIndexFlow = MutableStateFlow(0)
    val metadataFlow = MutableStateFlow(PlaybackMetadata())
    val sleepTimerFlow = MutableStateFlow<SleepTimerState?>(null)

    /**
     * Mots des phrases prononcées — le test émet dessus pour simuler une
     * narration qui avance, sans aucune synthèse.
     */
    val narratedSentenceWordsFlow = MutableSharedFlow<Int>(extraBufferCapacity = 64)

    override val sessionState: StateFlow<PlaybackSessionState> get() = sessionStateFlow
    override val isPlaying: StateFlow<Boolean> get() = isPlayingFlow
    override val currentSentenceIndex: StateFlow<Int> get() = currentSentenceIndexFlow
    override val narratedSentenceWords: SharedFlow<Int> get() = narratedSentenceWordsFlow
    override val metadata: StateFlow<PlaybackMetadata> get() = metadataFlow
    val narrationProgressFlow = MutableStateFlow<NarrationProgress?>(null)
    override val narrationProgress: StateFlow<NarrationProgress?> get() = narrationProgressFlow
    override val sleepTimer: StateFlow<SleepTimerState?> get() = sleepTimerFlow

    /** Publications passées à [startNarration], dans l'ordre. */
    val startedNarrations = mutableListOf<String>()
    var togglePlayPauseCount = 0
        private set

    override fun startNarration(publicationId: String) {
        startedNarrations += publicationId
    }

    override fun togglePlayPause() {
        togglePlayPauseCount++
    }

    var pauseForOtherAudioCount = 0
        private set

    override fun pauseForOtherAudio() {
        pauseForOtherAudioCount++
    }

    var pauseCount = 0
        private set

    override fun pause() {
        pauseCount++
    }

    var resumeCount = 0
        private set

    override fun resume() {
        resumeCount++
    }

    override fun skip(delta: Int) = Unit
    var stopCount = 0
        private set

    override fun stop() {
        stopCount++
    }
    override fun setSleepTimer(minutes: Int?) = Unit
    override fun setSleepTimerAtChapterEnd() = Unit
}

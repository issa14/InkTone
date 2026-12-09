package com.inktone.core.testing.fake

import com.inktone.domain.service.AudioPlayer
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.PlaybackPosition
import com.inktone.domain.service.PlayerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** [AudioPlayer] qui écoule sa file aussitôt et garde la trace des segments et des appels. */
class RecordingAudioPlayer : AudioPlayer {
    val played = mutableListOf<AudioSegment>()
    val events = mutableListOf<String>()
    override var sampleRate: Int = 22_050
    override val state = MutableStateFlow<PlayerState>(PlayerState.Idle)
    override val pendingCount: Int = 0
    override val playbackPosition: StateFlow<PlaybackPosition> =
        MutableStateFlow(PlaybackPosition(playedFrame = 0, sampleRate = 0, timestampNanos = null, valid = false))

    override fun enqueue(segment: AudioSegment) {
        played += segment
    }

    override fun play() {
        events += "play"
        state.value = PlayerState.Playing
    }

    override fun pause() {
        events += "pause"
        state.value = PlayerState.Paused
    }

    override fun resume() {
        events += "resume"
        state.value = PlayerState.Playing
    }

    override fun stop() {
        events += "stop"
        state.value = PlayerState.Stopped
    }

    override fun release() = Unit

    override fun setVolume(volume: Float) = Unit
}

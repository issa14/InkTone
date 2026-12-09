package com.inktone.domain.usecase

import com.inktone.domain.model.Sentence
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.VoiceProfileRepository
import com.inktone.domain.repository.profileFor
import com.inktone.domain.service.AudioPlayer
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.SentenceSplitter
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Lit un texte libre avec la voix InkTone de [ContentLanguage] choisie dans les réglages : même
 * chemin que l'extrait des Réglages (moteur, segment PCM, lecteur partagé), phrase par phrase et
 * sans surlignage. Suspend jusqu'à la fin de l'écoute ; l'annulation arrête le lecteur.
 *
 * @param synthesisDispatcher la synthèse locale peut être longue : jamais sur le fil principal.
 */
class ReadTextAloudUseCase(
    private val ttsEngine: TtsEngine,
    private val audioPlayer: AudioPlayer,
    private val playbackSession: PlaybackSession,
    private val voiceProfileRepository: VoiceProfileRepository,
    private val preferencesRepository: PreferencesRepository,
    private val synthesisDispatcher: CoroutineDispatcher,
) {
    /** @param paragraphs texte à lire, un paragraphe par élément ; chacun est découpé en phrases. */
    suspend operator fun invoke(paragraphs: List<String>, language: ContentLanguage) {
        val sentences = paragraphs
            .flatMap { paragraph -> SentenceSplitter.split(paragraph, language).map { it.first.trim() } }
            .filter { it.isNotEmpty() }
        if (sentences.isEmpty()) return
        val profile = voiceProfileRepository.profileFor(preferencesRepository.get(), language)
        // Le lecteur est partagé avec la narration d'un livre : elle cède la place.
        playbackSession.pauseForOtherAudio()
        try {
            var last: AudioSegment? = null
            sentences.forEachIndexed { index, text ->
                val segment = withContext(synthesisDispatcher) {
                    ttsEngine.synthesize(Sentence(index, text, 0, text.length), profile)
                }
                audioPlayer.sampleRate = segment.sampleRate
                audioPlayer.enqueue(segment)
                if (last == null) audioPlayer.play()
                last = segment
            }
            // Le lecteur ne passe pas à l'arrêt quand sa file se vide : la fin se déduit de la
            // file écoulée puis de la durée du dernier segment.
            while (audioPlayer.pendingCount > 0) delay(QUEUE_POLL_MS)
            delay((last?.durationMs ?: 0L) + END_MARGIN_MS)
        } finally {
            audioPlayer.stop()
        }
    }

    private companion object {
        const val QUEUE_POLL_MS = 100L
        const val END_MARGIN_MS = 300L
    }
}

package com.inktone.feature.reader

import com.inktone.domain.model.Sentence
import com.inktone.domain.model.VoiceProfile

/**
 * Rythme de la narration en cours, en millisecondes d'audio par caractère, tiré de la durée réelle
 * des phrases synthétisées (silence qui les suit compris). Propre à une voix et à son débit : en
 * changer repart d'une mesure vide. Aucune valeur avant [MIN_SAMPLES] phrases : une estimation
 * sur une ou deux phrases courtes varierait du simple au double.
 */
internal class NarrationPace {
    private var voice: VoiceProfile? = null
    private var chars = 0L
    private var durationMs = 0L
    private var samples = 0

    @Synchronized
    fun record(voice: VoiceProfile, sentenceChars: Int, phraseDurationMs: Long) {
        if (voice != this.voice) {
            this.voice = voice
            chars = 0L
            durationMs = 0L
            samples = 0
        }
        if (sentenceChars <= 0 || phraseDurationMs <= 0L) return
        chars += sentenceChars
        durationMs += phraseDurationMs
        samples++
    }

    @get:Synchronized
    val msPerChar: Double?
        get() = if (samples >= MIN_SAMPLES && chars > 0L) durationMs.toDouble() / chars else null

    private companion object {
        const val MIN_SAMPLES = 4
    }
}

/** Temps d'écoute restant dans [sentences], de la phrase [fromIndex] comprise à la fin du chapitre. */
internal fun remainingNarrationMs(sentences: List<Sentence>, fromIndex: Int, msPerChar: Double): Long {
    if (fromIndex !in sentences.indices) return 0L
    var chars = 0L
    for (i in fromIndex until sentences.size) chars += sentences[i].endOffset - sentences[i].startOffset
    return (chars * msPerChar).toLong()
}

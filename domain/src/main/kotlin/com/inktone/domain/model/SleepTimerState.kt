package com.inktone.domain.model

/**
 * Minuteur de sommeil de la narration : une durée décomptée, ou la fin du chapitre en cours.
 * Dans les dernières secondes d'une durée, la voix baisse jusqu'au silence ([isFading]).
 */
data class SleepTimerState(
    val remainingMs: Long,
    /**
     * Durée initialement armée. Retenue à part du restant : sans elle, l'écran
     * ne peut pas savoir QUELLE durée a été choisie une fois le décompte
     * entamé — la puce « 30 min » se désélectionnerait au bout d'une seconde.
     */
    val totalMs: Long = remainingMs,
    /** La voix baisse avant l'arrêt ; une secousse du téléphone relance alors la durée armée. */
    val isFading: Boolean = false,
    /**
     * La narration s'arrête à la fin du chapitre en cours, sans décompte : [remainingMs] et
     * [totalMs] valent alors 0. Le temps qui reste se lit dans le rythme de la narration.
     */
    val endOfChapter: Boolean = false,
) {
    init {
        require(remainingMs >= 0) { "remainingMs doit être positif ou nul" }
        require(totalMs >= remainingMs) { "totalMs ne peut pas être inférieur au temps restant" }
        require(!endOfChapter || totalMs == 0L) { "un arrêt en fin de chapitre n'a pas de durée" }
    }
}

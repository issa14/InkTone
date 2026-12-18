package com.inktone.domain.model

/**
 * Tache 9bis.3.3 — minuteur de sommeil, aucune brique domaine n'existait
 * avant cette tache (nouveau, pas dans les 10 phases). `fadeOutEnabled`
 * decrit l'intention (fondu sonore en fin de minuteur plutot qu'un arret
 * brutal) mais n'est pas encore applique par `AudioSegmentPlayer` — celui-ci
 * n'expose aucun controle de volume progressif aujourd'hui, seulement
 * play/stop (Tache 3.8). Le minuteur declenche donc pour l'instant un
 * `ReaderIntent.Pause` net a expiration, pas un fondu.
 */
data class SleepTimerState(
    val remainingMs: Long,
    /**
     * Durée initialement armée. Retenue à part du restant : sans elle, l'écran
     * ne peut pas savoir QUELLE durée a été choisie une fois le décompte
     * entamé — la puce « 30 min » se désélectionnerait au bout d'une seconde.
     */
    val totalMs: Long = remainingMs,
    // Faux : aucun fondu n'existe, le minuteur coupe net (audit UX D37) ; un
    // modèle qui annonce un fondu inexistant ferait semblant.
    val fadeOutEnabled: Boolean = false,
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

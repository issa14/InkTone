package com.inktone.feature.player

import com.inktone.domain.service.PlaybackSessionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Visibilité du mini-lecteur (P2), vérifiée en JVM : c'est la règle qui décide
 * si l'utilisateur a, ou non, un moyen d'arrêter la narration sans quitter
 * l'application.
 */
class MiniPlayerUiStateTest {

    private val narrating = MiniPlayerUiState(title = "Les Misérables", publicationId = "pub-1")

    @Test
    fun visible_pendant_la_lecture_la_synthese_et_la_pause() {
        listOf(
            PlaybackSessionState.PLAYING,
            PlaybackSessionState.BUFFERING,
            PlaybackSessionState.PAUSED,
        ).forEach { state ->
            assertTrue("$state doit afficher la barre", narrating.copy(sessionState = state).isVisible)
        }
    }

    @Test
    fun masque_quand_aucune_session_n_est_engagee() {
        listOf(PlaybackSessionState.IDLE, PlaybackSessionState.ERROR).forEach { state ->
            assertFalse("$state ne doit pas afficher la barre", narrating.copy(sessionState = state).isVisible)
        }
    }

    @Test
    fun masque_tant_qu_aucun_titre_n_est_connu() {
        // Une barre sans titre n'apprend rien et n'a nulle part où ramener.
        val sansTitre = narrating.copy(title = null, sessionState = PlaybackSessionState.PLAYING)
        assertFalse(sansTitre.isVisible)
    }

    // ───── Doublon avec le livre en cours de l'écran Lecture ─────

    @Test
    fun masque_quand_l_ecran_lecture_montre_deja_ce_livre() {
        // Le bouton « Écouter » du livre en cours pilote déjà la narration :
        // la barre y ferait apparaître un SECOND lecture/pause pour le même livre.
        val doublon = narrating.copy(
            sessionState = PlaybackSessionState.PLAYING,
            isRedundantWithCurrentBook = true,
        )
        assertFalse(doublon.isVisible)
    }

    @Test
    fun reste_affichee_quand_le_livre_en_cours_est_un_AUTRE_livre() {
        // Cas réel : on écoute A, on ouvre B pour le lire (`lastOpened` change,
        // la narration de A continue). Lecture montre B — cette barre est
        // alors la SEULE prise sur A, et le seul chemin de retour vers lui.
        val autreLivre = narrating.copy(
            sessionState = PlaybackSessionState.PLAYING,
            isRedundantWithCurrentBook = false,
        )
        assertTrue(autreLivre.isVisible)
    }

    @Test
    fun le_masquage_ne_vaut_que_pour_l_ecran_lecture() {
        // `isRedundantWithCurrentBook` n'est vrai que si l'appelant a signalé
        // que le livre en cours est à l'écran : ailleurs (Livres, Statistiques,
        // Réglages), la barre reste le seul contrôle disponible.
        val ailleurs = narrating.copy(
            sessionState = PlaybackSessionState.PAUSED,
            isRedundantWithCurrentBook = false,
        )
        assertTrue(ailleurs.isVisible)
    }
}

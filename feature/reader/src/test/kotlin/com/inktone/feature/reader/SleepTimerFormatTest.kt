package com.inktone.feature.reader

import com.inktone.core.ui.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Le décompte du minuteur affichait des minutes entières tronquées : un
 * minuteur de 30 minutes montrait « 29 min » pendant une minute pleine, puis
 * sautait à 28. Rien ne permettait de voir qu'il tournait réellement.
 */
class SleepTimerFormatTest {

    @Test
    fun affiche_les_secondes_en_dessous_dune_heure() {
        assertEquals(UiText(R.string.timer_remaining_minutes, 29L, 52L), formatSleepTimerRemaining(29 * 60_000L + 52_000L))
    }

    @Test
    fun sous_la_minute_seules_les_secondes_restent() {
        assertEquals(UiText(R.string.timer_remaining_seconds, 7L), formatSleepTimerRemaining(7_000L))
    }

    @Test
    fun au_dela_dune_heure_les_secondes_disparaissent() {
        // À cette échelle elles n'apprennent rien et allongent la ligne.
        assertEquals(UiText(R.string.timer_remaining_hours, 1L, 5L), formatSleepTimerRemaining(65 * 60_000L))
    }

    @Test
    fun arrondi_superieur_pour_ne_jamais_afficher_zero_avant_la_fin() {
        // 500 ms restantes : il RESTE du temps, afficher « 0 s » laisserait
        // croire que le minuteur est déjà passé.
        assertEquals(UiText(R.string.timer_remaining_seconds, 1L), formatSleepTimerRemaining(500L))
    }

    @Test
    fun zero_reste_zero() {
        assertEquals(UiText(R.string.timer_remaining_seconds, 0L), formatSleepTimerRemaining(0L))
    }

    @Test
    fun une_valeur_negative_ne_produit_pas_daffichage_absurde() {
        assertEquals(UiText(R.string.timer_remaining_seconds, 0L), formatSleepTimerRemaining(-1_000L))
    }
}

package com.inktone.feature.reader

import com.inktone.domain.model.progressionPercent
import com.inktone.core.ui.UiText
import com.inktone.core.ui.percentText
import com.inktone.core.ui.positionText
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tâche 3b.7, tests 1 et 9 — formatage de la ligne de statut et alignement de l'horloge. */
class StatusLineBarTest {

    @Test
    fun `le pourcentage de la ligne de statut est celui de la Bibliotheque`() {
        // Audit UX A19 puis 17 : un seul arrondi, par progressionPercent. Arrondir d'abord au
        // millième faisait 4 % de 3,496 %, quand l'accueil en affichait 3.
        assertEquals(35, progressionPercent(0.347f))
        assertEquals(3, progressionPercent(0.03496f))
        assertEquals("un livre entamé n'affiche jamais 0 %", 1, progressionPercent(0f))
        assertEquals("un livre terminé affiche 100 %", 100, progressionPercent(0.985f))
    }

    @Test
    fun `alignedDelayToNextMinuteMillis n est pas un delai fixe de 60000`() {
        // A 12s dans la minute, il reste 48s avant la minute pleine - pas 60s.
        val nowAt12SecondsIntoMinute = 12_000L
        assertEquals(48_000L, alignedDelayToNextMinuteMillis(nowAt12SecondsIntoMinute))
    }

    @Test
    fun `alignedDelayToNextMinuteMillis pile sur la minute donne un delai complet`() {
        assertEquals(60_000L, alignedDelayToNextMinuteMillis(0L))
        assertEquals(60_000L, alignedDelayToNextMinuteMillis(120_000L))
    }

    @Test
    fun `chapterCounterText affiche le compteur quand showPageCounter est vrai`() {
        assertEquals(UiText(R.string.status_counter, positionText(false, 11), 54, 54), chapterCounterText(12, 54, 54, showPageCounter = true))
        assertEquals(UiText(R.string.status_counter, UiText.Verbatim("Prologue"), 1, 47), chapterCounterText(3, 1, 47, showPageCounter = true, sectionTitle = "Prologue"))
    }

    @Test
    fun `chapterCounterText masque le compteur quand showPageCounter est faux`() {
        // Mesure partielle : jamais de total partiel présenté comme final.
        assertEquals(positionText(false, 11), chapterCounterText(12, 54, 54, showPageCounter = false))
    }

    // Audit UX B3 : un PDF n'a pas de chapitres.
    @Test
    fun `fixedPageCounterText ecrit Page N sur total`() {
        assertEquals(UiText(R.string.status_page_of_total, 31, 356), fixedPageCounterText(31, 356))
        assertEquals(positionText(true, 30), fixedPageCounterText(31, 0))
    }
}

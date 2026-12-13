package com.inktone.feature.reader.navigation

import com.inktone.domain.valueobject.Locator
import com.inktone.feature.reader.navigation.ExplicitNavigationKind.NEXT_CHAPTER
import com.inktone.feature.reader.navigation.ExplicitNavigationKind.PREVIOUS_CHAPTER
import com.inktone.feature.reader.navigation.ExplicitNavigationKind.RESTORE
import com.inktone.feature.reader.navigation.ExplicitNavigationKind.RETURN_TO_ANCHOR
import com.inktone.feature.reader.navigation.ExplicitNavigationKind.SEARCH
import com.inktone.feature.reader.navigation.ExplicitNavigationKind.SKIP_SENTENCE
import com.inktone.feature.reader.navigation.ExplicitNavigationKind.TOC
import com.inktone.feature.reader.navigation.NavigationEvent.ExplicitNavigation
import com.inktone.feature.reader.navigation.NavigationEvent.OpenDetour
import com.inktone.feature.reader.navigation.NavigationEvent.ReturnToAnchor
import com.inktone.feature.reader.navigation.NavigationEvent.TtsStarted
import com.inktone.feature.reader.navigation.NavigationEvent.ViewportMoved
import com.inktone.feature.reader.navigation.ReadingNavigationReducer.reduce
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingNavigationReducerTest {

    private val anchor = Locator(resourceHref = "ch1.xhtml", chapterIndex = 1, charOffset = 120)
    private val otherAnchor = Locator(resourceHref = "ch9.xhtml", chapterIndex = 9, charOffset = 0)
    private val target = ViewportPosition(chapterIndex = 4, sentenceIndex = 10)
    private val detour = NavigationMode.Detour(returnAnchor = anchor, target = target)
    private val here = ViewportPosition(chapterIndex = 1, sentenceIndex = 7)

    private fun moved(position: ViewportPosition, page: Int?, targetPage: Int?, fixed: Boolean = false) =
        ViewportMoved(position, pageIndex = page, detourTargetPageIndex = targetPage, isFixedPage = fixed)

    // ── Mode Normal ──

    @Test
    fun un_detour_garde_son_origine_meme_quand_on_en_ouvre_un_autre() {
        val fromNotes = reduce(NavigationMode.Normal, OpenDetour(target, current = null, committed = anchor, openedFromOutside = true)).mode
        assertEquals(true, (fromNotes as NavigationMode.Detour).openedFromOutside)

        // Une note ouverte ensuite depuis le panneau du Lecteur ne change ni l'ancre ni l'origine.
        val chained = reduce(fromNotes, OpenDetour(here, current = null, committed = otherAnchor)).mode as NavigationMode.Detour
        assertEquals(true, chained.openedFromOutside)
        assertEquals(anchor, chained.returnAnchor)

        val fromReader = reduce(NavigationMode.Normal, OpenDetour(target, current = here, committed = anchor)).mode
        assertEquals(false, (fromReader as NavigationMode.Detour).openedFromOutside)
    }

    @Test
    fun normal_ouvrir_un_detour_engage_la_position_affichee_et_garde_l_ancre() {
        val t = reduce(NavigationMode.Normal, OpenDetour(target, current = here, committed = anchor))
        assertEquals(NavigationMode.Detour(anchor, target), t.mode)
        assertEquals(here, t.persist)
        assertTrue(t.persistImmediately)
    }

    @Test
    fun normal_ouvrir_un_detour_a_l_ouverture_du_livre_n_ecrit_rien() {
        val t = reduce(NavigationMode.Normal, OpenDetour(target, current = null, committed = anchor))
        assertEquals(NavigationMode.Detour(anchor, target), t.mode)
        assertNull(t.persist)
    }

    @Test
    fun normal_defilement_ecrit_en_differe_et_credite() {
        val t = reduce(NavigationMode.Normal, moved(here, page = 2, targetPage = null))
        assertEquals(NavigationMode.Normal, t.mode)
        assertEquals(here, t.persist)
        assertFalse(t.persistImmediately)
        assertTrue(t.creditVisualProgress)
    }

    @Test
    fun normal_restauration_n_ecrit_pas() {
        val t = reduce(NavigationMode.Normal, ExplicitNavigation(here, RESTORE))
        assertEquals(NavigationMode.Normal, t.mode)
        assertNull(t.persist)
    }

    @Test
    fun normal_retour_a_l_ancre_n_ecrit_pas() {
        val t = reduce(NavigationMode.Normal, ExplicitNavigation(here, RETURN_TO_ANCHOR))
        assertNull(t.persist)
    }

    @Test
    fun normal_navigations_explicites_ecrivent_immediatement() {
        for (kind in listOf(NEXT_CHAPTER, PREVIOUS_CHAPTER, TOC, SEARCH, SKIP_SENTENCE)) {
            val t = reduce(NavigationMode.Normal, ExplicitNavigation(here, kind))
            assertEquals(kind.name, NavigationMode.Normal, t.mode)
            assertEquals(kind.name, here, t.persist)
            assertTrue(kind.name, t.persistImmediately)
            assertFalse(kind.name, t.creditVisualProgress)
        }
    }

    @Test
    fun normal_retour_puce_ne_fait_rien() {
        val t = reduce(NavigationMode.Normal, ReturnToAnchor)
        assertEquals(NavigationMode.Normal, t.mode)
        assertNull(t.persist)
        assertNull(t.navigateTo)
    }

    @Test
    fun normal_demarrage_tts_laisse_l_ecriture_a_l_ordonnanceur() {
        val t = reduce(NavigationMode.Normal, TtsStarted(here))
        assertEquals(NavigationMode.Normal, t.mode)
        assertNull(t.persist)
    }

    // ── Mode Détour ──

    @Test
    fun detour_seconde_note_conserve_l_ancre_d_origine() {
        val second = ViewportPosition(chapterIndex = 7, sentenceIndex = 3)
        val t = reduce(detour, OpenDetour(second, current = target, committed = otherAnchor))
        assertEquals(NavigationMode.Detour(anchor, second), t.mode)
        assertNull(t.persist)
    }

    @Test
    fun detour_deux_notes_successives_conservent_l_ancre() {
        val first = reduce(NavigationMode.Normal, OpenDetour(target, current = here, committed = anchor)).mode
        val second = reduce(first, OpenDetour(ViewportPosition(5, 0), current = target, committed = otherAnchor)).mode
        val third = reduce(second, OpenDetour(ViewportPosition(6, 0), current = null, committed = otherAnchor)).mode
        assertEquals(anchor, (third as NavigationMode.Detour).returnAnchor)
    }

    @Test
    fun detour_deux_pages_au_dela_ne_valent_pas_adoption() {
        val t = reduce(detour, moved(ViewportPosition(4, 30), page = 7, targetPage = 5))
        assertEquals(detour, t.mode)
        assertNull(t.persist)
        assertFalse(t.creditVisualProgress)
    }

    @Test
    fun detour_trois_pages_au_dela_valent_adoption() {
        val position = ViewportPosition(4, 40)
        val t = reduce(detour, moved(position, page = 8, targetPage = 5))
        assertEquals(NavigationMode.Normal, t.mode)
        assertEquals(position, t.persist)
        assertTrue(t.persistImmediately)
        assertFalse(t.creditVisualProgress)
    }

    @Test
    fun detour_reculer_ne_vaut_pas_adoption() {
        val t = reduce(detour, moved(ViewportPosition(4, 0), page = 0, targetPage = 5))
        assertEquals(detour, t.mode)
        assertNull(t.persist)
    }

    @Test
    fun detour_pagination_non_mesuree_ne_vaut_pas_adoption() {
        assertEquals(detour, reduce(detour, moved(ViewportPosition(4, 90), page = null, targetPage = 5)).mode)
        assertEquals(detour, reduce(detour, moved(ViewportPosition(4, 90), page = 20, targetPage = null)).mode)
    }

    @Test
    fun detour_defilement_vers_le_chapitre_suivant_vaut_adoption() {
        val position = ViewportPosition(5, 0)
        val t = reduce(detour, moved(position, page = 0, targetPage = null))
        assertEquals(NavigationMode.Normal, t.mode)
        assertEquals(position, t.persist)
    }

    @Test
    fun detour_defilement_vers_le_chapitre_precedent_ne_vaut_pas_adoption() {
        val t = reduce(detour, moved(ViewportPosition(3, 50), page = 12, targetPage = null))
        assertEquals(detour, t.mode)
        assertNull(t.persist)
    }

    @Test
    fun detour_pdf_une_ou_deux_pages_ne_valent_pas_adoption() {
        assertEquals(detour, reduce(detour, moved(ViewportPosition(5, 0), page = null, targetPage = null, fixed = true)).mode)
        assertEquals(detour, reduce(detour, moved(ViewportPosition(6, 0), page = null, targetPage = null, fixed = true)).mode)
    }

    @Test
    fun detour_pdf_trois_pages_valent_adoption() {
        val position = ViewportPosition(7, 0)
        val t = reduce(detour, moved(position, page = null, targetPage = null, fixed = true))
        assertEquals(NavigationMode.Normal, t.mode)
        assertEquals(position, t.persist)
    }

    @Test
    fun detour_chapitre_suivant_vaut_adoption() {
        val position = ViewportPosition(5, 0)
        val t = reduce(detour, ExplicitNavigation(position, NEXT_CHAPTER))
        assertEquals(NavigationMode.Normal, t.mode)
        assertEquals(position, t.persist)
    }

    @Test
    fun detour_navigations_explicites_hors_chapitre_suivant_deplacent_la_cible_sans_ecrire() {
        val position = ViewportPosition(2, 4)
        for (kind in listOf(PREVIOUS_CHAPTER, TOC, SEARCH, SKIP_SENTENCE)) {
            val t = reduce(detour, ExplicitNavigation(position, kind))
            assertEquals(kind.name, NavigationMode.Detour(anchor, position), t.mode)
            assertNull(kind.name, t.persist)
        }
    }

    @Test
    fun detour_restauration_et_retour_explicite_ne_changent_rien() {
        for (kind in listOf(RESTORE, RETURN_TO_ANCHOR)) {
            val t = reduce(detour, ExplicitNavigation(here, kind))
            assertEquals(kind.name, detour, t.mode)
            assertNull(kind.name, t.persist)
        }
    }

    @Test
    fun detour_la_puce_ramene_a_l_ancre_sans_ecrire() {
        val t = reduce(detour, ReturnToAnchor)
        assertEquals(NavigationMode.Normal, t.mode)
        assertEquals(anchor, t.navigateTo)
        assertNull(t.persist)
    }

    @Test
    fun detour_demarrage_tts_vaut_adoption() {
        val position = ViewportPosition(4, 12)
        val t = reduce(detour, TtsStarted(position))
        assertEquals(NavigationMode.Normal, t.mode)
        assertEquals(position, t.persist)
        assertTrue(t.persistImmediately)
    }

    @Test
    fun detour_seules_les_adoptions_ecrivent() {
        val events = listOf(
            OpenDetour(ViewportPosition(6, 0), current = target, committed = otherAnchor),
            moved(ViewportPosition(4, 20), page = 6, targetPage = 5),
            moved(ViewportPosition(4, 0), page = 0, targetPage = 5),
            moved(ViewportPosition(3, 0), page = 0, targetPage = null),
            moved(ViewportPosition(5, 0), page = null, targetPage = null, fixed = true),
            ExplicitNavigation(here, RESTORE),
            ExplicitNavigation(here, RETURN_TO_ANCHOR),
            ExplicitNavigation(here, PREVIOUS_CHAPTER),
            ExplicitNavigation(here, TOC),
            ExplicitNavigation(here, SEARCH),
            ExplicitNavigation(here, SKIP_SENTENCE),
            ReturnToAnchor,
        )
        for (event in events) {
            assertNull(event.toString(), reduce(detour, event).persist)
        }
    }
}

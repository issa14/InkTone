package com.inktone.domain.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchContextTest {

    @Test
    fun un_contexte_court_est_garde_entier() {
        assertEquals("Il leva les yeux.", SearchContext.tail("  Il leva les yeux. "))
        assertEquals("Personne ne bougea.", SearchContext.head("Personne ne bougea."))
    }

    @Test
    fun la_fin_d_une_longue_phrase_commence_a_un_mot_entier() {
        val phrase = "Le capitaine, qui n'avait rien dit depuis le départ du port, regarda longuement la mer avant de répondre."

        val tail = SearchContext.tail(phrase).removePrefix("…")

        assertTrue("coupe marquée", SearchContext.tail(phrase).startsWith("…"))
        assertTrue(tail.length <= SearchContext.MAX_LENGTH)
        assertTrue("« $tail » termine la phrase", phrase.endsWith(tail))
        assertTrue("« $tail » commence à un mot", phrase[phrase.length - tail.length - 1] == ' ')
    }

    @Test
    fun le_debut_d_une_longue_phrase_finit_a_un_mot_entier() {
        val phrase = "Le capitaine, qui n'avait rien dit depuis le départ du port, regarda longuement la mer avant de répondre."

        val head = SearchContext.head(phrase).removeSuffix("…")

        assertTrue("coupe marquée", SearchContext.head(phrase).endsWith("…"))
        assertTrue(head.length <= SearchContext.MAX_LENGTH)
        assertTrue("« $head » ouvre la phrase", phrase.startsWith(head))
        assertTrue("« $head » finit à un mot", phrase[head.length] == ' ')
    }

    @Test
    fun un_mot_sans_espace_plus_long_que_la_borne_est_coupe_a_la_borne() {
        val mot = "a".repeat(SearchContext.MAX_LENGTH + 20)

        assertEquals("…" + "a".repeat(SearchContext.MAX_LENGTH), SearchContext.tail(mot))
        assertEquals("a".repeat(SearchContext.MAX_LENGTH) + "…", SearchContext.head(mot))
    }
}

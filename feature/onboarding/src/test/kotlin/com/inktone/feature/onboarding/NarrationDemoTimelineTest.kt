package com.inktone.feature.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NarrationDemoTimelineTest {
    private val timeline = NarrationDemoTimeline(intArrayOf(100, 400, 900))

    @Test
    fun aucun_mot_n_est_actif_avant_le_premier_repere() {
        assertEquals(-1, timeline.activeWordAt(0))
        assertEquals(-1, timeline.activeWordAt(99))
    }

    @Test
    fun le_mot_actif_est_le_dernier_commence() {
        assertEquals(0, timeline.activeWordAt(100))
        assertEquals(0, timeline.activeWordAt(399))
        assertEquals(1, timeline.activeWordAt(400))
        assertEquals(2, timeline.activeWordAt(5_000))
    }

    @Test
    fun des_reperes_hors_d_ordre_sont_refuses() {
        assertThrows(IllegalArgumentException::class.java) { NarrationDemoTimeline(intArrayOf(400, 100)) }
    }

    @Test
    fun les_mots_gardent_leur_ponctuation() {
        val text = "L’année 1866, un phénomène."
        assertEquals(listOf("L’année", "1866,", "un", "phénomène."), wordRanges(text).map { text.substring(it) })
    }
}

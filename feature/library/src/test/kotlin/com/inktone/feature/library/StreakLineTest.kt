package com.inktone.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ligne de série de l'onglet Lecture, seul endroit où l'objectif du jour s'affiche. */
class StreakLineTest {

    private fun goal(streak: Int, record: Int) = DailyGoalState(todayMinutes = 0, goalMinutes = 30, streakDays = streak, recordDays = record)

    private fun line(streak: Int, record: Int) = streakLine(goal(streak, record))?.replace(' ', ' ')

    @Test
    fun serie_et_record_cote_a_cote() {
        assertEquals("série de 4 j · record 7 j", line(4, 7))
    }

    @Test
    fun une_serie_egale_au_record_le_dit_en_un_chiffre() {
        assertEquals("série de 5 j · votre record", line(5, 5))
    }

    @Test
    fun sans_serie_en_cours_le_record_reste() {
        assertEquals("record 7 j", line(0, 7))
        assertNull(line(0, 0))
    }
}

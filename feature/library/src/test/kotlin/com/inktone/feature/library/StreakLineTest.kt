package com.inktone.feature.library

import com.inktone.core.ui.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ligne de série de l'onglet Lecture, seul endroit où l'objectif du jour s'affiche. */
class StreakLineTest {

    private fun line(streak: Int, record: Int) =
        streakLine(DailyGoalState(todayMinutes = 0, goalMinutes = 30, streakDays = streak, recordDays = record))

    @Test
    fun serie_et_record_cote_a_cote() {
        assertEquals(UiText(R.string.home_streak_and_record, 4, 7), line(4, 7))
    }

    @Test
    fun une_serie_egale_au_record_le_dit_en_un_chiffre() {
        assertEquals(UiText(R.string.home_streak_is_record, 5), line(5, 5))
    }

    @Test
    fun sans_serie_en_cours_le_record_reste() {
        assertEquals(UiText(R.string.home_streak_record_only, 7), line(0, 7))
        assertNull(line(0, 0))
    }
}

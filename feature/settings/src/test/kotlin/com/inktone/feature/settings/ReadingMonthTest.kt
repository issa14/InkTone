package com.inktone.feature.settings

import com.inktone.domain.model.DailyReadingStats
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadingMonthTest {

    private val today = LocalDate.of(2026, 11, 27)

    private fun minutes(date: String, visual: Long, tts: Long = 0) =
        DailyReadingStats(date = date, visualMs = visual * 60_000, ttsMs = tts * 60_000)

    @Test
    fun `le mois commence au bon jour de la semaine et compte tous ses jours`() {
        val month = buildReadingMonth(today, emptyList(), dailyGoalMinutes = 30)

        assertEquals("Novembre 2026", month.title)
        // Le 1er novembre 2026 est un dimanche : six cases vides du lundi au samedi.
        assertEquals(6, month.leadingBlanks)
        assertEquals(30, month.days.size)
    }

    @Test
    fun `chaque jour prend son etat selon les minutes lues et l'objectif`() {
        val month = buildReadingMonth(
            today,
            listOf(minutes("2026-11-03", 10), minutes("2026-11-04", 20, tts = 15), minutes("2026-10-31", 90)),
            dailyGoalMinutes = 30,
        )

        assertEquals(ReadingDayState.READ, month.days[2].state)
        assertEquals("lecture et écoute comptent ensemble", ReadingDayState.GOAL_REACHED, month.days[3].state)
        assertEquals(ReadingDayState.NOT_READ, month.days[4].state)
        assertEquals(ReadingDayState.FUTURE, month.days[27].state)
        assertEquals(2, month.readDays)
        assertEquals(1, month.goalDays)
    }

    @Test
    fun `seul le jour courant est marque aujourd'hui`() {
        val month = buildReadingMonth(today, emptyList(), dailyGoalMinutes = 30)

        assertEquals(listOf(27), month.days.filter { it.isToday }.map { it.dayOfMonth })
    }
}

package com.inktone.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ReadingMonthTest {

    private val today = LocalDate.of(2026, 11, 27)
    private val november = YearMonth.of(2026, 11)

    private fun minutes(vararg entries: Pair<String, Long>) = entries.associate { (date, min) -> LocalDate.parse(date) to min }

    @Test
    fun `le mois commence au bon jour de la semaine et compte tous ses jours`() {
        val month = buildReadingMonth(november, today, emptyMap(), dailyGoalMinutes = 30)

        assertEquals("Novembre 2026", month.title)
        // Le 1er novembre 2026 est un dimanche : six cases vides du lundi au samedi.
        assertEquals(6, month.leadingBlanks)
        assertEquals(30, month.days.size)
    }

    @Test
    fun `la teinte suit le temps lu rapporte a l'objectif`() {
        val month = buildReadingMonth(
            november,
            today,
            minutes("2026-11-03" to 14, "2026-11-04" to 15, "2026-11-05" to 29, "2026-11-06" to 30, "2026-10-31" to 90),
            dailyGoalMinutes = 30,
        )

        assertEquals(ReadingDayState.READ_UNDER_HALF, month.days[2].state)
        assertEquals("la moitié de l'objectif suffit", ReadingDayState.READ_OVER_HALF, month.days[3].state)
        assertEquals(ReadingDayState.READ_OVER_HALF, month.days[4].state)
        assertEquals(ReadingDayState.GOAL_REACHED, month.days[5].state)
        assertEquals(ReadingDayState.NOT_READ, month.days[6].state)
        assertEquals(ReadingDayState.FUTURE, month.days[27].state)
        assertEquals("un jour d'un autre mois ne compte pas", 4, month.readDays)
        assertEquals(1, month.goalDays)
    }

    @Test
    fun `seul le jour courant est marque aujourd'hui`() {
        val month = buildReadingMonth(november, today, emptyMap(), dailyGoalMinutes = 30)

        assertEquals(listOf(27), month.days.filter { it.isToday }.map { it.dayOfMonth })
    }

    @Test
    fun `un mois passe n'a ni jour a venir ni aujourd'hui`() {
        val month = buildReadingMonth(YearMonth.of(2026, 3), today, minutes("2026-03-31" to 40), dailyGoalMinutes = 30)

        assertTrue(month.days.none { it.state == ReadingDayState.FUTURE || it.isToday })
        assertEquals(ReadingDayState.GOAL_REACHED, month.days.last().state)
    }

    @Test
    fun `le mois du passage a l'heure d'ete garde tous ses jours`() {
        // Le 29 mars 2026 : passage à l'heure d'été en France.
        val month = buildReadingMonth(YearMonth.of(2026, 3), today, minutes("2026-03-29" to 5), dailyGoalMinutes = 30)

        assertEquals(31, month.days.size)
        assertEquals(6, month.leadingBlanks) // le 1er mars 2026 est un dimanche
        assertEquals(ReadingDayState.READ_UNDER_HALF, month.days[28].state)
    }
}

package com.inktone.feature.settings

import com.inktone.domain.model.DailyReadingStats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Jour du calendrier de lecture de l'onglet Plus. */
enum class ReadingDayState { NOT_READ, READ, GOAL_REACHED, FUTURE }

data class ReadingDay(val dayOfMonth: Int, val state: ReadingDayState, val isToday: Boolean)

/**
 * Mois en cours, semaines du lundi au dimanche : [leadingBlanks] cases vides avant le 1er,
 * puis un [ReadingDay] par jour du mois.
 */
data class ReadingMonth(val title: String, val leadingBlanks: Int, val days: List<ReadingDay>) {
    val readDays: Int get() = days.count { it.state == ReadingDayState.READ || it.state == ReadingDayState.GOAL_REACHED }
    val goalDays: Int get() = days.count { it.state == ReadingDayState.GOAL_REACHED }
}

/**
 * Construit le mois de [today] depuis les minutes lues par jour ([DailyReadingStats.date] au
 * format ISO, heure locale). Lecture et écoute comptent ensemble, comme pour l'objectif.
 */
internal fun buildReadingMonth(today: LocalDate, daily: List<DailyReadingStats>, dailyGoalMinutes: Int): ReadingMonth {
    val minutesByDate = daily.associate { it.date to (it.visualMs + it.ttsMs) / 60_000L }
    val first = today.withDayOfMonth(1)
    val goal = dailyGoalMinutes.coerceAtLeast(1)
    val days = (1..today.lengthOfMonth()).map { dayOfMonth ->
        val date = first.withDayOfMonth(dayOfMonth)
        val minutes = minutesByDate[date.toString()] ?: 0L
        val state = when {
            date.isAfter(today) -> ReadingDayState.FUTURE
            minutes >= goal -> ReadingDayState.GOAL_REACHED
            minutes > 0 -> ReadingDayState.READ
            else -> ReadingDayState.NOT_READ
        }
        ReadingDay(dayOfMonth, state, isToday = date == today)
    }
    val title = first.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.FRENCH)
        .replaceFirstChar { it.titlecase(Locale.FRENCH) } + " " + first.year
    return ReadingMonth(title, leadingBlanks = first.dayOfWeek.value - DayOfWeek.MONDAY.value, days = days)
}

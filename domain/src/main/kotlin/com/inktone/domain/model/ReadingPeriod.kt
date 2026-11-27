package com.inktone.domain.model

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Période civile des statistiques : un mois ou une année du calendrier, pas une
 * fenêtre glissante. « Novembre 2026 » se lit et se compare mieux que « les
 * 30 derniers jours », et le calendrier de lecture est civil.
 */
sealed interface ReadingPeriod {
    /** Premier jour inclus. */
    val start: LocalDate

    /** Premier jour exclu. */
    val endExclusive: LocalDate

    fun previous(): ReadingPeriod
    fun next(): ReadingPeriod

    data class Month(val yearMonth: YearMonth) : ReadingPeriod {
        override val start: LocalDate get() = yearMonth.atDay(1)
        override val endExclusive: LocalDate get() = yearMonth.plusMonths(1).atDay(1)
        override fun previous() = Month(yearMonth.minusMonths(1))
        override fun next() = Month(yearMonth.plusMonths(1))
    }

    data class Year(val year: Int) : ReadingPeriod {
        override val start: LocalDate get() = LocalDate.of(year, 1, 1)
        override val endExclusive: LocalDate get() = LocalDate.of(year + 1, 1, 1)
        override fun previous() = Year(year - 1)
        override fun next() = Year(year + 1)
    }
}

/** Début de la période en millisecondes, à minuit heure locale. */
fun ReadingPeriod.startMillis(zone: ZoneId): Long = start.atStartOfDay(zone).toInstant().toEpochMilli()

/** Fin exclue de la période en millisecondes, à minuit heure locale. */
fun ReadingPeriod.endMillis(zone: ZoneId): Long = endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()

package com.inktone.feature.statistics

import com.inktone.core.ui.UiText
import java.time.YearMonth
import java.time.ZoneId

/** « novembre 2026 » ; “November 2026”. Capitale initiale pour un titre. */
internal fun monthYearText(yearMonth: YearMonth, capitalized: Boolean): UiText =
    UiText.Date(yearMonth.firstDayMillis(), "MMMMy", capitalized = capitalized)

/** Mois abrégé de la frise : « Oct. », « Déc. 2025 » ; “Oct”, “Dec 2025”. */
internal fun shortMonthText(yearMonth: YearMonth, withYear: Boolean): UiText =
    UiText.Date(yearMonth.firstDayMillis(), if (withYear) "MMMy" else "MMM", capitalized = true)

/** Nom du mois seul, en titre : « Novembre » ; “November”. */
internal fun monthText(yearMonth: YearMonth): UiText =
    UiText.Date(yearMonth.firstDayMillis(), "MMMM", capitalized = true)

private fun YearMonth.firstDayMillis(): Long =
    atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

package com.inktone.core.ui

import java.time.ZoneId

/**
 * Formats communs dans la langue de l'interface (glossaire, règles de forme). Ils
 * remplacent ceux de `FrenchTypography.kt`, figés en français, à mesure que leurs
 * appelants passent aux ressources (Lot Interface anglaise, palier 2).
 */

/** Durée : « 45 min », « 1 h 05 » ; “45 min”, “1 h 05 min”. */
fun durationText(totalMinutes: Long): UiText {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        UiText(R.string.format_duration_hours_minutes, hours.toInt(), minutes.toInt())
    } else {
        UiText(R.string.format_duration_minutes, minutes.toInt())
    }
}

/** Pourcentage entier : « 42 % » ; “42%”. */
fun percentText(value: Int): UiText = UiText(R.string.format_percent, value)

/** Taille de fichier en unités binaires : « 1,59 Go » ; “1.59 GB”. */
fun fileSizeText(bytes: Long): UiText = when {
    bytes < 1024 -> UiText(R.string.format_size_bytes, bytes.coerceAtLeast(0).toInt())
    bytes < 1024 * 1024 -> UiText(R.string.format_size_kilobytes, bytes / 1024.0)
    bytes < 1024 * 1024 * 1024 -> UiText(R.string.format_size_megabytes, bytes / (1024.0 * 1024.0))
    else -> UiText(R.string.format_size_gigabytes, bytes / (1024.0 * 1024.0 * 1024.0))
}

/**
 * Multiplicateur (vitesse) : « 1,0× », « 0,75× » ; “1.0×”. Deux décimales seulement quand la
 * valeur en a besoin (audit UX B9).
 */
fun multiplierText(value: Float): UiText {
    val hundredths = kotlin.math.round(value * 100).toInt()
    val id = if (hundredths % 10 == 0) R.string.format_multiplier_one_decimal else R.string.format_multiplier_two_decimals
    return UiText(id, value)
}

/**
 * Nom d'un thème de lecture : traduit pour un thème intégré, reconnu à son [id] ; celui
 * que l'utilisateur a donné ([displayName]) pour un thème personnalisé.
 */
fun readingThemeNameText(id: String, displayName: String): UiText = when (id) {
    "papier_clair" -> UiText(R.string.reading_theme_papier_clair)
    "obsidienne" -> UiText(R.string.reading_theme_obsidienne)
    "sepia_vintage" -> UiText(R.string.reading_theme_sepia_vintage)
    "sauge_olive" -> UiText(R.string.reading_theme_sauge_olive)
    "open_dyslexic_espacement" -> UiText(R.string.reading_theme_open_dyslexic)
    "noir_absolu_amoled" -> UiText(R.string.reading_theme_noir_absolu)
    else -> UiText.Verbatim(displayName)
}

/**
 * « Page N » pour une page de PDF, « Chapitre N » sinon (audit UX B3) ; [chapterIndex]
 * compte à partir de 0. Valeurs simples : core/ui ne dépend pas du domaine.
 */
fun positionText(isFixedPage: Boolean, chapterIndex: Int): UiText =
    UiText(if (isFixedPage) R.string.format_position_page else R.string.format_position_chapter, chapterIndex + 1)

/** Moment passé : « il y a 2 jours », puis la date au-delà d'une semaine. */
fun relativeTimeText(
    at: Long,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): UiText {
    val minutes = (now - at).coerceAtLeast(0) / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> UiText(R.string.format_time_just_now)
        hours < 1 -> UiText.Plural(R.plurals.format_time_minutes_ago, minutes.toInt())
        days < 1 -> UiText.Plural(R.plurals.format_time_hours_ago, hours.toInt())
        days < 7 -> UiText.Plural(R.plurals.format_time_days_ago, days.toInt())
        else -> UiText(R.string.format_time_on_date, UiText.Date(at, "dMMMy", zone))
    }
}

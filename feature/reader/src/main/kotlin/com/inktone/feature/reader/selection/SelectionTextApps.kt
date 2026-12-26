package com.inktone.feature.reader.selection

/** Mots au-delà desquels une sélection n'est plus un terme à chercher dans un dictionnaire. */
private const val DEFINABLE_MAX_WORDS = 3
private const val DEFINABLE_MAX_CHARS = 48

/** « Définir » n'a de sens que pour un mot ou une courte locution (« pomme de terre »). */
internal fun isDefinable(selectedText: String): Boolean {
    val trimmed = selectedText.trim()
    if (trimmed.isEmpty() || trimmed.length > DEFINABLE_MAX_CHARS) return false
    return trimmed.split(Regex("\\s+")).size <= DEFINABLE_MAX_WORDS
}

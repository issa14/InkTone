package com.inktone.feature.onboarding

/**
 * Repères de l'extrait narré de l'onboarding : [wordStartsMs] donne le début de chaque mot
 * du texte affiché, dans l'ordre, tel que l'alignement l'a mesuré sur l'audio embarqué.
 */
internal class NarrationDemoTimeline(private val wordStartsMs: IntArray) {
    init {
        require(wordStartsMs.isNotEmpty()) { "Extrait sans repère" }
        require(wordStartsMs.asList().zipWithNext().all { (a, b) -> a <= b }) { "Repères hors d'ordre" }
    }

    val wordCount: Int get() = wordStartsMs.size

    fun startOf(word: Int): Int = wordStartsMs[word]

    /** Mot prononcé à [positionMs] ; -1 avant le premier mot. */
    fun activeWordAt(positionMs: Int): Int = wordStartsMs.indexOfLast { it <= positionMs }
}

/** Plages des mots de [text] : chaque suite de caractères sans espace, ponctuation comprise. */
internal fun wordRanges(text: String): List<IntRange> =
    Regex("\\S+").findAll(text).map { it.range }.toList()

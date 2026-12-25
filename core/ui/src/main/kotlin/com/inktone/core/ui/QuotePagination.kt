package com.inktone.core.ui

/** Nombre de cartes au plus : au-delà, le passage est coupé et le partage le dit. */
internal const val QUOTE_MAX_PAGES = 8

/** Lignes d'une carte, [last] comprise. */
internal data class QuotePage(val first: Int, val last: Int)

/** [truncated] : des lignes restent au-delà de la dernière carte. */
internal data class QuotePagination(val pages: List<QuotePage>, val truncated: Boolean)

/**
 * Répartit les lignes d'un long passage sur plusieurs cartes. La première porte le guillemet
 * ([firstHeight]), la dernière le livre et la note ([lastHeight]), les autres tout l'espace
 * ([middleHeight]). Une carte ne commence ni ne finit sur une ligne vide, et la dernière
 * reçoit au moins deux lignes.
 *
 * @param lineHeights hauteur de chaque ligne du passage, dans l'ordre.
 * @param isBlank la ligne ne porte aucun texte (entre deux paragraphes).
 */
internal fun paginateQuote(
    lineHeights: List<Int>,
    isBlank: (Int) -> Boolean,
    firstHeight: Int,
    middleHeight: Int,
    lastHeight: Int,
    maxPages: Int = QUOTE_MAX_PAGES,
): QuotePagination {
    val count = lineHeights.size
    fun nextText(from: Int): Int = (from until count).firstOrNull { !isBlank(it) } ?: count

    /** Première ligne qui ne tient plus dans [height] à partir de [from] ; au moins une ligne passe. */
    fun end(from: Int, height: Int): Int {
        var used = 0
        var line = from
        while (line < count && (line == from || used + lineHeights[line] <= height)) used += lineHeights[line++]
        return line
    }

    fun page(from: Int, until: Int): QuotePage {
        var last = until - 1
        while (last > from && isBlank(last)) last--
        return QuotePage(from, last)
    }

    val pages = mutableListOf<QuotePage>()
    var start = nextText(0)
    while (start < count) {
        val isFirst = pages.isEmpty()
        // La dernière carte permise ferme le partage, quitte à couper.
        val closing = pages.size == maxPages - 1
        // Une carte à la fois première et dernière perd le haut et le bas.
        val closingHeight = if (isFirst) lastHeight - (middleHeight - firstHeight) else lastHeight
        val closingEnd = end(start, closingHeight)
        if (closingEnd >= count || closing) {
            pages += page(start, closingEnd)
            return QuotePagination(pages, truncated = closingEnd < count)
        }
        // Deux lignes au moins restent pour la carte suivante.
        val until = minOf(end(start, if (isFirst) firstHeight else middleHeight), maxOf(start + 1, count - 2))
        pages += page(start, until)
        start = nextText(until)
    }
    return QuotePagination(pages, truncated = false)
}

package com.inktone.feature.reader

/**
 * Pages groupées en planches pour la double page : la couverture seule, puis les
 * pages deux à deux, paire à gauche comme dans un livre ouvert. Sans [spreads],
 * une page par planche.
 */
internal class PageSpreads(private val pageCount: Int, private val spreads: Boolean) {

    val count: Int = if (!spreads || pageCount <= 1) pageCount else 1 + pageCount / 2

    fun pagesOf(spread: Int): List<Int> = when {
        !spreads -> listOf(spread)
        spread == 0 -> listOf(0)
        else -> listOf(2 * spread - 1, 2 * spread).filter { it < pageCount }
    }

    fun spreadOf(page: Int): Int = if (!spreads) page else (page + 1) / 2
}

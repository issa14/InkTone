package com.inktone.infrastructure.parser

/**
 * Correspondance entre le texte d'une page (offsets des `Locator`) et ses caractères
 * PDFium : [rawIndices] donne, pour chaque offset, l'index PDFium dont vient le
 * caractère (-1 : aucun).
 */
internal class PdfPageTextMap(private val rawIndices: IntArray, rawCount: Int) {

    private val offsetByRaw = IntArray(rawCount.coerceAtLeast(0)) { -1 }.also { byRaw ->
        rawIndices.forEachIndexed { offset, raw -> if (raw in byRaw.indices) byRaw[raw] = offset }
    }

    /**
     * Offset du caractère PDFium [raw], ou du plus proche qui figure dans le texte :
     * un trait de coupure retiré ou une espace répétée n'y ont pas d'offset à eux.
     * `null` si [raw] est négatif (aucun caractère sous le point) ou loin de tout texte.
     */
    fun offsetOf(raw: Int): Int? {
        if (raw !in offsetByRaw.indices) return null
        for (distance in 0..NEAREST_SEARCH) {
            offsetByRaw.getOrNull(raw + distance)?.takeIf { it >= 0 }?.let { return it }
            offsetByRaw.getOrNull(raw - distance)?.takeIf { it >= 0 }?.let { return it }
        }
        return null
    }

    /** Suites contiguës d'index PDFium qui portent les offsets [start, [endExclusive]). */
    fun rawRuns(start: Int, endExclusive: Int): List<IntRange> {
        val raws = (start.coerceAtLeast(0) until endExclusive.coerceAtMost(rawIndices.size))
            .map { rawIndices[it] }
            .filter { it >= 0 }
            .sorted()
        if (raws.isEmpty()) return emptyList()
        val runs = mutableListOf<IntRange>()
        var runStart = raws.first()
        var previous = runStart
        for (raw in raws.drop(1)) {
            // Un écart d'un caractère (espace ou fin de ligne non reprise) ne coupe pas la suite.
            if (raw > previous + 2) {
                runs += runStart..previous
                runStart = raw
            }
            previous = raw
        }
        runs += runStart..previous
        return runs
    }

    private companion object {
        const val NEAREST_SEARCH = 3
    }
}

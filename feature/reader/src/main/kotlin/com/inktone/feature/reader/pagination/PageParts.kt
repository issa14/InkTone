package com.inktone.feature.reader.pagination

/** Partie d'une plage de page : du texte courant, ou une rangée de tableau. */
internal sealed interface PagePart {
    data class Text(val range: IntRange) : PagePart

    data class Row(val row: MeasuredTableRow) : PagePart
}

/**
 * Découpe [range] (bornes incluses, repère de la mesure) autour des rangées de tableau qu'elle
 * contient. Le séparateur qui borde une rangée n'appartient à aucune partie : laissé au texte,
 * il y ajouterait une ligne vide que la mesure n'a pas comptée.
 */
internal fun pageParts(range: IntRange, rows: List<MeasuredTableRow>, text: CharSequence): List<PagePart> {
    if (range.isEmpty()) return emptyList()
    val parts = mutableListOf<PagePart>()
    var cursor = range.first

    fun addText(from: Int, toInclusive: Int) {
        var start = from
        var end = toInclusive
        while (start <= end && text[start].isBlockSeparator()) start++
        while (end >= start && text[end].isBlockSeparator()) end--
        if (start <= end) parts += PagePart.Text(start..end)
    }

    for (row in rows) {
        if (row.offsetRange.last < range.first || row.offsetRange.first > range.last) continue
        addText(cursor, row.offsetRange.first - 1)
        parts += PagePart.Row(row)
        cursor = row.offsetRange.last + 1
    }
    if (parts.isEmpty()) return listOf(PagePart.Text(range))
    addText(cursor, minOf(range.last, text.length - 1))
    return parts
}

private fun Char.isBlockSeparator(): Boolean = this == '\n' || this == ChapterTextMeasurer.PARAGRAPH_SEPARATOR_INVISIBLE

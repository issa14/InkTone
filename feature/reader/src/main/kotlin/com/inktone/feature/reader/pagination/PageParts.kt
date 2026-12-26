package com.inktone.feature.reader.pagination

/** Partie d'une plage de page : du texte, à la largeur de la colonne ou à celle d'un paragraphe en retrait de fin, ou une rangée de tableau. */
internal sealed interface PagePart {
    data class Text(val range: IntRange, val narrowed: NarrowedBlock? = null) : PagePart

    data class Row(val row: MeasuredTableRow) : PagePart

    /** Espace entre deux parties, que la mesure a compté. */
    data class Gap(val heightPx: Float) : PagePart
}

/**
 * Découpe [range] (bornes incluses, repère de la mesure) autour des rangées de tableau et des
 * paragraphes en retrait de fin qu'elle touche, chacun mis en page à sa propre largeur. Le
 * séparateur qui borde une partie n'appartient à aucune : laissé au texte, il y ajouterait une
 * ligne vide que la mesure n'a pas comptée. Celui qui porte un espace le rend en [PagePart.Gap],
 * à la hauteur que donne [spaces] (offset du séparateur → px), sauf en haut et en bas de la page.
 */
internal fun pageParts(
    range: IntRange,
    rows: List<MeasuredTableRow>,
    text: CharSequence,
    narrowed: List<NarrowedBlock> = emptyList(),
    spaces: Map<Int, Float> = emptyMap(),
): List<PagePart> {
    if (range.isEmpty()) return emptyList()
    val parts = mutableListOf<PagePart>()
    var cursor = range.first
    var pendingGap = 0f

    fun add(part: PagePart) {
        if (pendingGap > 0f && parts.isNotEmpty()) parts += PagePart.Gap(pendingGap)
        pendingGap = 0f
        parts += part
    }

    fun addText(from: Int, toInclusive: Int, narrowedBlock: NarrowedBlock? = null) {
        var start = from
        var end = toInclusive
        while (start <= end && text[start].isBlockSeparator()) pendingGap += spaces[start++] ?: 0f
        while (end >= start && text[end].isBlockSeparator()) end--
        if (start <= end) add(PagePart.Text(start..end, narrowedBlock))
        for (separator in end + 1..toInclusive) pendingGap += spaces[separator] ?: 0f
    }

    val own = (rows.map { it.offsetRange to it } + narrowed.map { it.offsetRange to it })
        .filter { (offsets, _) -> offsets.last >= range.first && offsets.first <= range.last }
        .sortedBy { (offsets, _) -> offsets.first }
    if (own.isEmpty()) return listOf(PagePart.Text(range))
    for ((offsets, item) in own) {
        addText(cursor, offsets.first - 1)
        when (item) {
            is MeasuredTableRow -> add(PagePart.Row(item))
            is NarrowedBlock -> addText(maxOf(cursor, offsets.first), minOf(offsets.last, range.last), item)
        }
        cursor = offsets.last + 1
    }
    addText(cursor, minOf(range.last, text.length - 1))
    return parts
}

/** Hauteur de chaque séparateur qui porte un espace : il occupe seul une ligne de la mesure. */
internal fun ChapterMeasurement.separatorSpaces(): Map<Int, Float> =
    lines.filter { annotatedString.getOrNull(it.startOffset) == ChapterTextMeasurer.PARAGRAPH_SEPARATOR_INVISIBLE }
        .associate { it.startOffset to it.bottom - it.top }

private fun Char.isBlockSeparator(): Boolean = this == '\n' || this == ChapterTextMeasurer.PARAGRAPH_SEPARATOR_INVISIBLE

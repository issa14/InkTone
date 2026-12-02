package com.inktone.infrastructure.parser

import kotlin.math.abs

/**
 * Ligne de texte d'une page, telle que PDFium la rend : coordonnées en points,
 * [y] croissant vers le haut, du premier caractère ([left], [y]) et du dernier
 * ([right]). [fontSize] n'a de sens que comparée aux autres lignes de la page.
 */
internal data class PdfTextLine(
    val text: String,
    val left: Float,
    val right: Float,
    val y: Float,
    val fontSize: Float,
    /** Index PDFium du premier caractère de [text] ; -1 si inconnu. */
    val rawStart: Int = -1,
)

/** Paragraphe ou titre ([isHeading]) reconstitué, sur une seule ligne. */
internal data class PdfTextBlock(val text: String, val isHeading: Boolean = false)

/**
 * Reconstitue les paragraphes d'une page depuis ses lignes visuelles : sans cela,
 * chaque ligne valait un paragraphe, donc une phrase pour la narration.
 *
 * Le retrait de première ligne est l'indice le plus sûr ; l'écart vertical, la
 * ligne courte finissant une phrase, le tiret de dialogue et la taille de police
 * le complètent.
 */
internal fun layOutPdfText(lines: List<PdfTextLine>): List<PdfTextBlock> = layOutPdfTextMapped(lines).map { it.block }

/** Bloc reconstitué et, pour chacun de ses caractères, l'index PDFium dont il vient (-1 : aucun). */
internal class MappedPdfTextBlock(val block: PdfTextBlock, val rawIndices: IntArray)

/** [layOutPdfText], en gardant d'où vient chaque caractère : la géométrie du texte en dépend. */
internal fun layOutPdfTextMapped(lines: List<PdfTextLine>): List<MappedPdfTextBlock> {
    val body = withoutFurniture(lines.filter { it.text.isNotBlank() })
    if (body.isEmpty()) return emptyList()
    val page = PageMetrics.of(body)
    val blocks = mutableListOf<MappedPdfTextBlock>()
    val current = StringBuilder()
    val currentRaw = ArrayList<Int>()
    var currentIsHeading = false
    fun flush() {
        val (text, raw) = cleanPdfTextMapped(current.toString(), currentRaw.toIntArray())
        if (text.isNotEmpty()) blocks += MappedPdfTextBlock(PdfTextBlock(text, currentIsHeading), raw)
        current.clear()
        currentRaw.clear()
    }
    body.forEachIndexed { index, line ->
        val isHeading = page.isHeading(line)
        if (index > 0 && (isHeading != currentIsHeading || page.startsParagraph(body, index))) flush()
        if (current.isEmpty()) {
            currentIsHeading = isHeading
        } else if (!endsWithHardHyphen(current)) {
            current.append(' ')
            currentRaw += -1
        }
        val lead = line.text.indexOfFirst { !it.isWhitespace() }
        val trimmed = line.text.trim()
        current.append(trimmed)
        trimmed.indices.forEach { currentRaw += if (line.rawStart >= 0) line.rawStart + lead + it else -1 }
    }
    flush()
    return blocks
}

/** Coupures de mots et espaces : le texte d'un paragraphe, prêt à être lu. */
internal fun cleanPdfText(text: String): String = cleanPdfTextMapped(text, IntArray(text.length) { -1 }).first

/** [cleanPdfText], chaque caractère produit gardant l'index de [raw] du caractère dont il vient. */
internal fun cleanPdfTextMapped(text: String, raw: IntArray): Pair<String, IntArray> {
    val out = StringBuilder(text.length)
    val outRaw = ArrayList<Int>(text.length)
    fun emit(char: Char, from: Int) {
        out.append(char)
        outRaw += raw.getOrElse(from) { -1 }
    }
    var index = 0
    while (index < text.length) {
        val char = text[index]
        when {
            char == LINE_HYPHEN || char == '\u0002' -> {
                // PDFium fusionne les deux lignes d'un mot coupé. Le tiret
                // disparaît, sauf s'il appartient au mot.
                if (isRealHyphen(out, text, index + 1)) emit('-', index)
            }
            char == SOFT_HYPHEN || char == '\u0000' -> Unit
            char.isWhitespace() && char != NO_BREAK_SPACE && char != NARROW_NO_BREAK_SPACE ->
                if (out.isNotEmpty() && out.last() != ' ') emit(' ', index)
            else -> emit(char, index)
        }
        index++
    }
    val start = out.indexOfFirst { it != ' ' }.let { if (it < 0) out.length else it }
    val end = out.indexOfLast { it != ' ' } + 1
    if (start >= end) return "" to IntArray(0)
    return out.substring(start, end) to outRaw.subList(start, end).toIntArray()
}

private fun isRealHyphen(before: CharSequence, text: String, next: Int): Boolean {
    val left = before.takeLastWhile { it.isLetter() || it == '-' || it == '\'' || it == '’' }
    val rest = text.substring(next.coerceAtMost(text.length))
    val right = rest.takeWhile { it.isLetter() }.lowercase()
    return when {
        right.isEmpty() -> false
        // « Tel|Aviv » : un mot coupé ne reprend pas par une capitale, sauf tout en capitales.
        rest.first().isUpperCase() && left.lastOrNull()?.isLowerCase() == true -> true
        // « c'est-à|dire », « vis-à|vis » : déjà composé.
        left.contains('-') -> true
        right == "même" || right == "mêmes" -> true
        // « Exigerait|elle » : en français, un mot ne se coupe pas entre consonne et voyelle.
        right in INVERTED_PRONOUNS -> left.lastOrNull() == 't' || left.lastOrNull() == 'd'
        // « Pensez|vous », « dis|moi » : le pronom suit une finale verbale qui ne se coupe pas devant lui.
        right in VERB_PRONOUN_ENDINGS -> left.lastOrNull()?.let { it in VERB_PRONOUN_ENDINGS.getValue(right) } == true
        else -> false
    }
}

private fun endsWithHardHyphen(text: CharSequence): Boolean =
    text.length >= 2 && text.last() == '-' && text[text.length - 2].isLetter()

/** Retire le numéro de page en bas et le titre courant, plus petit, en haut : la narration les lisait. */
private fun withoutFurniture(lines: List<PdfTextLine>): List<PdfTextLine> {
    if (lines.size < MIN_LINES_FOR_FURNITURE) return lines
    val size = median(lines.map { it.fontSize })
    val footer = lines.minBy { it.y }.takeIf { PAGE_NUMBER.matches(it.text.trim()) }
    val header = lines.maxBy { it.y }.takeIf { it.fontSize < size * FURNITURE_SIZE_RATIO }
    return lines
        .filterNot { it === footer || it === header }
        // Numéro collé au mot coupé qui termine la page.
        .map { it.copy(text = it.text.replace(GLUED_PAGE_NUMBER, "")) }
}

private class PageMetrics(
    private val left: Float,
    private val right: Float,
    private val pitch: Float,
    private val fontSize: Float,
) {
    private val indent = pitch * INDENT_RATIO

    fun isHeading(line: PdfTextLine): Boolean =
        fontSize > 0f && line.fontSize >= fontSize * HEADING_SIZE_RATIO && line.text.length <= MAX_HEADING_LENGTH

    fun startsParagraph(lines: List<PdfTextLine>, index: Int): Boolean {
        val line = lines[index]
        val previous = lines[index - 1]
        val isIndented = line.left > left + indent
        val endsSentence = previous.text.trimEnd().lastOrNull() in SENTENCE_ENDS
        // Une ligne qui porte une coupure en recouvre deux.
        val visualLines = 1 + previous.text.count { it == LINE_HYPHEN }
        return when {
            line.text.trimStart().first() in CLOSING_PUNCTUATION -> false
            previous.y - line.y > pitch * (visualLines + GAP_RATIO) -> true
            line.text.trimStart().startsWith("— ") && (endsSentence || isIndented) -> true
            // Retrait par rapport à la ligne précédente, ou alinéa isolé entre deux alinéas.
            isIndented && line.left > previous.left + indent -> true
            isIndented -> returnsToMargin(lines, index) || (endsSentence && right - previous.right > pitch)
            previous.left > left + indent && isCentered(previous) -> true
            else -> endsSentence && right - previous.right > (right - left) * SHORT_LINE_RATIO
        }
    }

    /** Première ligne d'un alinéa : pleine, et suivie d'une ligne à la marge. Une citation en retrait n'est pas pleine. */
    private fun returnsToMargin(lines: List<PdfTextLine>, index: Int): Boolean =
        right - lines[index].right <= pitch &&
            lines.getOrNull(index + 1)?.let { it.left <= left + indent } == true

    private fun isCentered(line: PdfTextLine): Boolean {
        val leftGap = line.left - left
        val rightGap = right - line.right
        return rightGap > indent && abs(leftGap - rightGap) < pitch
    }

    companion object {
        fun of(lines: List<PdfTextLine>): PageMetrics {
            val gaps = lines.zipWithNext { a, b -> a.y - b.y }.filter { it > 1f }
            val pitch = if (gaps.isEmpty()) DEFAULT_PITCH else median(gaps)
            // Marge : le bord le plus à gauche partagé par deux lignes au moins, une
            // seule peut dépasser (lettrine, signe en marge).
            val lefts = lines.map { it.left }.sorted()
            val left = lefts.zipWithNext().firstOrNull { (a, b) -> b - a < pitch * INDENT_RATIO }?.first ?: lefts.first()
            return PageMetrics(left, lines.maxOf { it.right }, pitch, median(lines.map { it.fontSize }))
        }
    }
}

private fun median(values: List<Float>): Float = values.sorted()[values.size / 2]

private const val LINE_HYPHEN = '￾'
private const val SOFT_HYPHEN = '­'
private const val NO_BREAK_SPACE = ' '
private const val NARROW_NO_BREAK_SPACE = ' '

private const val DEFAULT_PITCH = 14f
private const val INDENT_RATIO = 0.3f
private const val GAP_RATIO = 0.7f
private const val SHORT_LINE_RATIO = 0.25f
private const val HEADING_SIZE_RATIO = 1.15f
private const val FURNITURE_SIZE_RATIO = 0.75f
private const val MAX_HEADING_LENGTH = 80
private const val MIN_LINES_FOR_FURNITURE = 4

private val SENTENCE_ENDS: Set<Char?> = setOf('.', '!', '?', '…', '»', '”', '"', ':', ')')
private val CLOSING_PUNCTUATION = setOf('.', ',', ';', ')', '»', '”', '!', '?', ':')
private val INVERTED_PRONOUNS = setOf("il", "elle", "ils", "elles", "on")
private val VERB_PRONOUN_ENDINGS = mapOf(
    "vous" to "sz", "nous" to "sz",
    "je" to "sx", "tu" to "sx",
    "moi" to "esz", "toi" to "esz",
    "ci" to "eix",
)
private val PAGE_NUMBER = Regex("""\W{0,3}\d{1,4}\W{0,3}""")
private val GLUED_PAGE_NUMBER = Regex("""￾\d{1,4}\s*$""")

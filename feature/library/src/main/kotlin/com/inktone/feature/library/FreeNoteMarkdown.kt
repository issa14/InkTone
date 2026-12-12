package com.inktone.feature.library

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.inktone.core.designsystem.emphasized
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.model.cleanedForDisplay

/** Marques de début de ligne que propose la barre de l'éditeur de notes libres. */
internal enum class MarkdownLinePrefix(val marker: String) {
    HEADING("# "),
    BULLET("- "),
    CHECKLIST("- [ ] "),
}

private const val CHECKED_TASK = "- [x] "

/** Ordre de reconnaissance : une tâche commence aussi par la marque de liste. */
private val KnownMarkers = listOf(MarkdownLinePrefix.CHECKLIST.marker, CHECKED_TASK, "- ", "# ", "> ")

/**
 * Pose [prefix] au début de la ligne du curseur, le retire s'il y est déjà, ou remplace une autre
 * marque. Sur une ligne de tâche, « Tâches » coche ou décoche.
 */
internal fun TextFieldValue.toggledLinePrefix(prefix: MarkdownLinePrefix): TextFieldValue {
    val lineStart = text.lastIndexOf('\n', selection.min - 1) + 1
    val existing = KnownMarkers.firstOrNull { text.startsWith(it, lineStart) }
    val replacement = when {
        prefix == MarkdownLinePrefix.CHECKLIST && existing == MarkdownLinePrefix.CHECKLIST.marker -> CHECKED_TASK
        prefix == MarkdownLinePrefix.CHECKLIST && existing == CHECKED_TASK -> MarkdownLinePrefix.CHECKLIST.marker
        existing == prefix.marker -> ""
        else -> prefix.marker
    }
    val removedEnd = lineStart + (existing?.length ?: 0)
    val delta = replacement.length - (removedEnd - lineStart)
    fun shift(offset: Int) = when {
        offset >= removedEnd -> offset + delta
        offset > lineStart -> lineStart + replacement.length
        else -> offset
    }
    return TextFieldValue(
        text = text.substring(0, lineStart) + replacement + text.substring(removedEnd),
        selection = TextRange(shift(selection.start), shift(selection.end)),
    )
}

/** Remplace la sélection par [snippet] dicté, séparé du mot précédent par une espace. */
internal fun TextFieldValue.withDictation(snippet: String): TextFieldValue {
    val before = text.substring(0, selection.min)
    val needsSpace = before.isNotEmpty() && !before.last().isWhitespace()
    return replaceSelection(if (needsSpace) " $snippet" else snippet)
}

/** Insère [block] au curseur comme un paragraphe à part, séparé du texte voisin par une ligne vide. */
internal fun TextFieldValue.withParagraph(block: String): TextFieldValue {
    val before = text.substring(0, selection.min)
    val after = text.substring(selection.max)
    val leading = when {
        before.isEmpty() || before.endsWith("\n\n") -> ""
        before.endsWith("\n") -> "\n"
        else -> "\n\n"
    }
    val trailing = when {
        after.startsWith("\n\n") -> ""
        after.startsWith("\n") || after.isEmpty() -> "\n"
        else -> "\n\n"
    }
    return replaceSelection(leading + block.trimEnd('\n') + trailing)
}

/**
 * Position du lien d'une citation dans le texte libre. [lineStart]/[lineEnd] bornent la ligne
 * d'attribution (« — Titre »), seule zone interactive ; [blockStart]/[blockEnd] bornent la citation
 * entière, que le menu secondaire retire ou copie.
 */
internal data class CitationTextRange(
    val citation: FreeNoteCitation,
    val lineStart: Int,
    val lineEnd: Int,
    val blockStart: Int,
    val blockEnd: Int,
)

/** Retrait d'une citation, avec le voisinage qui permet de la remettre à sa place à l'annulation. */
data class CitationRemoval(
    val citation: FreeNoteCitation,
    val beforeContext: String = "",
    val afterContext: String = "",
)

private data class LineSpan(val start: Int, val end: Int)

private fun String.lineSpans(): List<LineSpan> = buildList {
    var start = 0
    while (start <= length) {
        val breakAt = indexOf('\n', start)
        val end = if (breakAt < 0) length else breakAt
        add(LineSpan(start, end))
        if (breakAt < 0) break
        start = breakAt + 1
    }
}

private const val QuotePrefix = "> "
private const val AttributionPrefix = "> — "

/**
 * Ligne qui identifie une citation dans le texte : son attribution quand le livre est connu, sinon
 * sa première ligne. Volontairement indépendante du corps du passage, pour qu'une correction de
 * frappe dans la citation ne casse pas son lien (audit UX P2 — retour au passage cité).
 */
internal fun FreeNoteCitation.anchorLine(): String {
    val source = publicationTitle?.cleanedForDisplay()?.trim()?.takeIf { it.isNotEmpty() }
    return if (source != null) "$AttributionPrefix$source" else "> « ${excerpt.trim()} »"
}

/**
 * Apparie chaque citation à sa ligne d'attribution dans [text] — une citation par occurrence, dans
 * l'ordre, pour que deux passages du même livre ne se confondent pas.
 */
internal fun findCitationTextRanges(
    text: String,
    citations: List<FreeNoteCitation>,
): List<CitationTextRange> {
    if (citations.isEmpty() || text.isEmpty()) return emptyList()
    val lines = text.lineSpans()
    val used = BooleanArray(lines.size)
    return citations.mapNotNull { citation ->
        val anchor = citation.anchorLine()
        val index = lines.indices.firstOrNull { !used[it] && text.substring(lines[it].start, lines[it].end).trimEnd() == anchor }
            ?: return@mapNotNull null
        used[index] = true
        // La citation peut couvrir plusieurs lignes de texte cité : on remonte tant qu'elles citent.
        var first = index
        while (first > 0 && text.startsWith(QuotePrefix, lines[first - 1].start)) first--
        CitationTextRange(
            citation = citation,
            lineStart = lines[index].start,
            lineEnd = lines[index].end,
            blockStart = lines[first].start,
            blockEnd = lines[index].end,
        )
    }.sortedBy { it.lineStart }
}

/** Retire la citation entière, sans laisser la ligne vide qu'elle laisserait derrière elle. */
internal fun TextFieldValue.withoutCitation(range: CitationTextRange): TextFieldValue {
    if (range.blockStart !in 0..text.length || range.blockEnd !in range.blockStart..text.length) return this
    val before = text.substring(0, range.blockStart).trimEnd('\n')
    val after = text.substring(range.blockEnd).trimStart('\n')
    val separator = if (before.isNotEmpty() && after.isNotEmpty()) "\n\n" else ""
    return TextFieldValue(before + separator + after, TextRange(before.length + separator.length))
}

/**
 * Remet les citations annulées à leur place : après le texte qui les précédait, sinon avant celui qui
 * les suivait, sinon en fin de note. Le texte libre autour peut avoir bougé, jamais le repère.
 */
internal fun TextFieldValue.restoreCitations(removals: List<CitationRemoval>): TextFieldValue {
    var restored = this
    removals.forEach { removal ->
        if (findCitationTextRanges(restored.text, listOf(removal.citation)).isNotEmpty()) return@forEach
        val anchor = removal.beforeContext.takeIf { it.isNotEmpty() }?.let(restored.text::lastIndexOf)
            ?.takeIf { it >= 0 }
            ?.let { it + removal.beforeContext.length }
            ?: removal.afterContext.takeIf { it.isNotEmpty() }?.let(restored.text::indexOf)?.takeIf { it >= 0 }
            ?: restored.text.length
        restored = TextFieldValue(restored.text, TextRange(anchor))
            .withParagraph(formatHighlightQuote(removal.citation))
    }
    return restored
}

private fun TextFieldValue.replaceSelection(insert: String): TextFieldValue {
    val start = selection.min
    return TextFieldValue(
        text = text.substring(0, start) + insert + text.substring(selection.max),
        selection = TextRange(start + insert.length),
    )
}

/** Citation Markdown d'un passage surligné, suivie de son livre. */
internal fun formatHighlightQuote(quote: QuoteCandidate): String {
    return formatHighlightQuote(quote.excerpt, quote.publicationTitle)
}

internal fun formatHighlightQuote(citation: FreeNoteCitation): String =
    formatHighlightQuote(citation.excerpt, citation.publicationTitle)

private fun formatHighlightQuote(excerpt: String, publicationTitle: String?): String {
    val source = publicationTitle?.cleanedForDisplay()?.trim()?.takeIf { it.isNotEmpty() }
    val block = "> « ${excerpt.trim()} »"
    return if (source != null) "$block\n> — $source" else block
}

/**
 * Mise en forme légère du Markdown pendant la frappe, sans masquer les marques : titres en gras,
 * citations en italique, tâches cochées barrées. Le texte et ses positions restent inchangés.
 */
internal class MarkdownVisualTransformation(
    private val markerColor: Color,
    private val mutedColor: Color,
    /** Couleur du lien vers le passage : la ligne d'attribution d'une citation. */
    private val accentColor: Color = markerColor,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(styleMarkdown(text.text, markerColor, mutedColor, accentColor), OffsetMapping.Identity)

    override fun equals(other: Any?): Boolean =
        other is MarkdownVisualTransformation &&
            other.markerColor == markerColor &&
            other.mutedColor == mutedColor &&
            other.accentColor == accentColor

    override fun hashCode(): Int = 31 * markerColor.hashCode() + mutedColor.hashCode()
}

private val HeadingMarker = Regex("^#{1,6} ")

/** Intertitre : mise en relief de l'échelle typographique, un peu plus grand que le corps. */
private val HeadingStyle = TextStyle().emphasized().toSpanStyle().copy(fontSize = 1.2.em)

/** Lien d'une citation : mise en relief de l'échelle, la couleur vient du passage. */
private val AttributionStyle = TextStyle().emphasized().toSpanStyle()

/**
 * Marqueur Markdown effacé à l'affichage : transparent et de largeur nulle. Le texte tapé garde ses
 * marques (elles restent éditées et exportées), mais la citation ne montre que le passage et sa puce.
 */
private val HiddenMarker = SpanStyle(color = Color.Transparent, fontSize = 0.sp)

internal fun styleMarkdown(
    text: String,
    markerColor: Color,
    mutedColor: Color,
    accentColor: Color = markerColor,
): AnnotatedString = buildAnnotatedString {
    append(text)
    var lineStart = 0
    for (line in text.split('\n')) {
        val lineEnd = lineStart + line.length
        val heading = HeadingMarker.find(line)
        when {
            heading != null -> {
                addStyle(HeadingStyle, lineStart, lineEnd)
                addStyle(SpanStyle(color = markerColor), lineStart, lineStart + heading.value.length)
            }
            // Ligne d'attribution : c'est le lien vers le passage, seule zone interactive de la citation.
            line.startsWith(AttributionPrefix) -> {
                val prefixEnd = lineStart + AttributionPrefix.length
                addStyle(AttributionStyle.copy(color = accentColor), prefixEnd, lineEnd)
                addStyle(HiddenMarker, lineStart, prefixEnd)
            }
            line.startsWith(QuotePrefix) -> {
                addStyle(SpanStyle(fontStyle = FontStyle.Italic, color = mutedColor), lineStart + QuotePrefix.length, lineEnd)
                addStyle(HiddenMarker, lineStart, lineStart + QuotePrefix.length)
            }
            line.startsWith(CHECKED_TASK) -> {
                addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = mutedColor), lineStart + CHECKED_TASK.length, lineEnd)
                addStyle(SpanStyle(color = markerColor), lineStart, lineStart + CHECKED_TASK.length)
            }
            line.startsWith(MarkdownLinePrefix.CHECKLIST.marker) ->
                addStyle(SpanStyle(color = markerColor), lineStart, lineStart + MarkdownLinePrefix.CHECKLIST.marker.length)
            line.startsWith("- ") -> addStyle(SpanStyle(color = markerColor), lineStart, lineStart + 2)
        }
        lineStart = lineEnd + 1
    }
}

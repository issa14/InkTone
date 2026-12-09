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
import com.inktone.core.designsystem.emphasized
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

private fun TextFieldValue.replaceSelection(insert: String): TextFieldValue {
    val start = selection.min
    return TextFieldValue(
        text = text.substring(0, start) + insert + text.substring(selection.max),
        selection = TextRange(start + insert.length),
    )
}

/** Citation Markdown d'un passage surligné, suivie de son livre. */
internal fun formatHighlightQuote(quote: QuoteCandidate): String {
    val excerpt = quote.excerpt.trim()
    val source = quote.publicationTitle?.cleanedForDisplay()?.trim()?.takeIf { it.isNotEmpty() }
    return if (source != null) "> « $excerpt »\n> — $source" else "> « $excerpt »"
}

/**
 * Mise en forme légère du Markdown pendant la frappe, sans masquer les marques : titres en gras,
 * citations en italique, tâches cochées barrées. Le texte et ses positions restent inchangés.
 */
internal class MarkdownVisualTransformation(
    private val markerColor: Color,
    private val mutedColor: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(styleMarkdown(text.text, markerColor, mutedColor), OffsetMapping.Identity)

    override fun equals(other: Any?): Boolean =
        other is MarkdownVisualTransformation && other.markerColor == markerColor && other.mutedColor == mutedColor

    override fun hashCode(): Int = 31 * markerColor.hashCode() + mutedColor.hashCode()
}

private val HeadingMarker = Regex("^#{1,6} ")

/** Intertitre : mise en relief de l'échelle typographique, un peu plus grand que le corps. */
private val HeadingStyle = TextStyle().emphasized().toSpanStyle().copy(fontSize = 1.2.em)

internal fun styleMarkdown(text: String, markerColor: Color, mutedColor: Color): AnnotatedString = buildAnnotatedString {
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
            line.startsWith("> ") -> {
                addStyle(SpanStyle(fontStyle = FontStyle.Italic, color = mutedColor), lineStart, lineEnd)
                addStyle(SpanStyle(color = markerColor), lineStart, lineStart + 2)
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

package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphIntrinsics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import java.util.WeakHashMap
import kotlin.math.abs

/**
 * Position horizontale de [offset] sur [line], telle que le texte est dessiné.
 *
 * Deux écarts de `getHorizontalPosition` sur Android 14 (V2206), que suivent aussi
 * `getPathForRange` et `getBoundingBox` :
 * - une ligne justifiée est dessinée jusqu'au bord, mais ses positions restent
 *   celles du texte non justifié : tout dérive vers la gauche au fil de la ligne.
 *   Android ne modifie que l'espace ordinaire (U+0020), à parts égales, en
 *   l'élargissant ou, avec la coupure « paragraphe », en le resserrant ; l'écart
 *   est réparti de même ;
 * - la fin d'une ligne coupée par une césure est aussi le début de la suivante :
 *   sa position est alors celle du bord gauche de la ligne d'après ;
 * - sur une ligne coupée dans un mot, la case de la dernière lettre s'étire jusqu'au
 *   bord : la largeur ajoutée par la justification se mesure alors sur le texte de la
 *   ligne, trait d’union compris ([cutLine]).
 */
internal fun TextLayoutResult.justifiedHorizontal(offset: Int, line: Int): Float {
    val start = getLineStart(line)
    val visibleEnd = getLineEnd(line, visibleEnd = true)
    val clamped = offset.coerceIn(start, visibleEnd)
    // Fin d'une ligne coupée dans un mot : la case de sa dernière lettre est étirée, sa position mesurée.
    val natural = cutLine(line)?.takeIf { clamped == visibleEnd }?.naturalEnd ?: naturalHorizontal(clamped, line)
    val extra = justificationExtra(line)
    if (extra == 0f) return natural
    val text = layoutInput.text
    val spaces = (start until visibleEnd).count { text[it] == ' ' }
    if (spaces == 0) return natural
    val before = (start until clamped).count { text[it] == ' ' }
    return natural + extra * before / spaces
}

/** Case de [offset] telle que dessinée : `getBoundingBox` recalé en largeur sur [justifiedHorizontal]. */
internal fun TextLayoutResult.justifiedBoundingBox(offset: Int): Rect {
    val box = getBoundingBox(offset)
    val line = getLineForOffset(offset)
    val start = justifiedHorizontal(offset, line)
    val end = justifiedHorizontal(offset + 1, line)
    return Rect(minOf(start, end), box.top, maxOf(start, end), box.bottom)
}

private fun TextLayoutResult.naturalHorizontal(offset: Int, line: Int): Float {
    val sharedWithNextLine = offset == getLineEnd(line) && line < lineCount - 1 && offset > getLineStart(line)
    return if (sharedWithNextLine) getBoundingBox(offset - 1).right else getHorizontalPosition(offset, usePrimaryDirection = true)
}

/** Largeur ajoutée (ou retirée) par la justification à [line] ; 0 pour une ligne qui ne l'est pas. */
private fun TextLayoutResult.justificationExtra(line: Int): Float {
    if (layoutInput.style.textAlign != TextAlign.Justify) return 0f
    // Dernière ligne d'un paragraphe : jamais justifiée.
    if (line == lineCount - 1) return 0f
    val end = getLineEnd(line)
    val text = layoutInput.text
    if (end > 0 && text[end - 1] == '\n') return 0f
    cutLine(line)?.let { return it.extra }
    return getLineRight(line) - naturalHorizontal(getLineEnd(line, visibleEnd = true), line)
}

/** Ligne coupée dans un mot : largeur ajoutée par la justification, et position naturelle de sa fin. */
private class CutLine(val extra: Float, val naturalEnd: Float)

/** Mesures des lignes coupées dans un mot, par mise en page : faites une fois. */
private val cutLines = WeakHashMap<TextLayoutResult, MutableMap<Int, CutLine?>>()

/** Null si [line] ne finit pas au milieu d'un mot, ou n'est pas justifiée. */
private fun TextLayoutResult.cutLine(line: Int): CutLine? {
    if (layoutInput.style.textAlign != TextAlign.Justify || line == lineCount - 1) return null
    val end = getLineEnd(line)
    val text = layoutInput.text
    if (end !in 1 until text.length || text[end - 1].isWhitespace() || text[end].isWhitespace()) return null
    return cutLines.getOrPut(this) { HashMap() }.getOrPut(line) {
        val start = getLineStart(line)
        val left = getHorizontalPosition(start, usePrimaryDirection = true)
        val words = naturalWidth(start, end, "")
        // La césure ajoute un trait d'union ; une coupure après un trait d'union du texte, non.
        val drawn = if (text[end - 1].isLetter() && text[end].isLetter()) naturalWidth(start, end, "-") else words
        CutLine(extra = getLineRight(line) - (left + drawn), naturalEnd = left + words)
    }
}

/** Largeur du texte [start]..[end] suivi de [suffix], sur une ligne, sans justification. */
private fun TextLayoutResult.naturalWidth(start: Int, end: Int, suffix: String): Float {
    val text = layoutInput.text
    return ParagraphIntrinsics(
        text = text.substring(start, end) + suffix,
        style = layoutInput.style.copy(textAlign = TextAlign.Start, textIndent = null),
        spanStyles = text.spanStyles.mapNotNull { span ->
            val from = maxOf(span.start, start) - start
            val to = minOf(span.end, end) - start
            if (from < to) AnnotatedString.Range(span.item, from, to) else null
        },
        placeholders = emptyList(),
        density = layoutInput.density,
        fontFamilyResolver = layoutInput.fontFamilyResolver,
    ).maxIntrinsicWidth
}

/**
 * Curseur (position entre deux caractères) le plus proche de [position], tel que le
 * texte est dessiné : l'inverse de [justifiedHorizontal]. `getOffsetForPosition`
 * répond pour le texte non justifié et vise un mot plus loin en fin de ligne.
 */
internal fun TextLayoutResult.justifiedCaretAt(position: Offset): Int {
    val line = getLineForVerticalPosition(position.y)
    val start = getLineStart(line)
    val end = getLineEnd(line, visibleEnd = true)
    return (start..end).minBy { abs(justifiedHorizontal(it, line) - position.x) }
}

/**
 * Caractère dessiné sous [position], tel que le texte est dessiné : celui dont la
 * case contient l'abscisse, ou le plus proche hors de la ligne. Sert l'appui long
 * et le tap, qui visent un caractère et non un intervalle.
 */
internal fun TextLayoutResult.justifiedCharAt(position: Offset): Int {
    val line = getLineForVerticalPosition(position.y)
    val start = getLineStart(line)
    val end = getLineEnd(line, visibleEnd = true)
    if (end <= start) return start
    for (offset in start until end) {
        if (position.x < justifiedHorizontal(offset + 1, line)) return offset
    }
    return end - 1
}

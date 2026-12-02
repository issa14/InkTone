package com.inktone.feature.reader

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign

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
 *   sa position est alors celle du bord gauche de la ligne d'après.
 */
internal fun TextLayoutResult.justifiedHorizontal(offset: Int, line: Int): Float {
    val start = getLineStart(line)
    val visibleEnd = getLineEnd(line, visibleEnd = true)
    val clamped = offset.coerceIn(start, visibleEnd)
    val natural = naturalHorizontal(clamped, line)
    val extra = justificationExtra(line)
    if (extra == 0f) return natural
    val text = layoutInput.text
    val spaces = (start until visibleEnd).count { text[it] == ' ' }
    if (spaces == 0) return natural
    val before = (start until clamped).count { text[it] == ' ' }
    return natural + extra * before / spaces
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
    if (end > 0 && layoutInput.text[end - 1] == '\n') return 0f
    return getLineRight(line) - naturalHorizontal(getLineEnd(line, visibleEnd = true), line)
}

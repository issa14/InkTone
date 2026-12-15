package com.inktone.feature.reader.rendering

import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.ListMarker
import com.inktone.domain.model.ListMarkerStyle
import com.inktone.feature.reader.justifiedHorizontal

/*
 * Puces et numéros des listes : dessinés dans le retrait du bloc, à gauche de sa première ligne,
 * comme les images en ligne par-dessus le texte. Le texte mesuré par la pagination et ses offsets
 * (narration, recherche, positions) restent ceux du livre.
 */

/** Annotation qui porte le libellé de la marque, sur le premier caractère de l'élément de liste. */
private const val LIST_MARKER_TAG = "inktone.listMarker"

/** Marque [block] s'il est un élément de liste, sur son premier caractère à [start] dans le texte construit. */
internal fun AnnotatedString.Builder.addListMarker(block: BookBlock, start: Int) {
    val marker = (block as? BookBlock.ParagraphBlock)?.listMarker ?: return
    addStringAnnotation(LIST_MARKER_TAG, listMarkerLabel(marker), start, start + 1)
}

/** Libellé de [marker] : puce, ou numéro suivi d'un point ; un rang hors de portée d'un style s'écrit en chiffres. */
internal fun listMarkerLabel(marker: ListMarker): String {
    val n = marker.ordinal
    return when (marker.style) {
        ListMarkerStyle.DISC -> "•"
        ListMarkerStyle.CIRCLE -> "◦"
        ListMarkerStyle.SQUARE -> "▪"
        ListMarkerStyle.DECIMAL -> "$n."
        ListMarkerStyle.LOWER_ALPHA -> "${alphabetic(n) ?: n}."
        ListMarkerStyle.UPPER_ALPHA -> "${alphabetic(n)?.uppercase() ?: n}."
        ListMarkerStyle.LOWER_ROMAN -> "${roman(n) ?: n}."
        ListMarkerStyle.UPPER_ROMAN -> "${roman(n)?.uppercase() ?: n}."
    }
}

/** a, b, …, z, aa, ab… comme `lower-alpha` ; `null` pour un rang nul ou négatif. */
private fun alphabetic(n: Int): String? {
    if (n <= 0) return null
    val letters = StringBuilder()
    var rest = n
    while (rest > 0) {
        rest -= 1
        letters.append('a' + rest % 26)
        rest /= 26
    }
    return letters.reverse().toString()
}

/** Chiffres romains en minuscules, de 1 à 3999 comme `lower-roman` ; `null` au-delà. */
private fun roman(n: Int): String? {
    if (n !in 1..3999) return null
    val out = StringBuilder()
    var rest = n
    for ((value, symbol) in ROMAN) {
        while (rest >= value) {
            out.append(symbol)
            rest -= value
        }
    }
    return out.toString()
}

private val ROMAN = listOf(
    1000 to "m", 900 to "cm", 500 to "d", 400 to "cd", 100 to "c", 90 to "xc",
    50 to "l", 40 to "xl", 10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i",
)

/** Marque mesurée, à dessiner avec son bord droit en [right] et sa ligne de base en [baseline]. */
internal class ListMarkerSlot(val layout: TextLayoutResult, val left: Float, val baseline: Float)

/**
 * Marques de [text] dans [layout], mesurées dans [style] sans son alignement ni son retrait :
 * chacune finit un demi-em avant le premier caractère de son élément, sur sa ligne de base, à sa
 * droite dans un paragraphe écrit de droite à gauche.
 * À calculer une fois par mise en page (`drawWithCache`).
 */
internal fun listMarkerSlots(text: AnnotatedString, layout: TextLayoutResult, measurer: TextMeasurer, style: TextStyle): List<ListMarkerSlot> {
    val annotations = text.getStringAnnotations(LIST_MARKER_TAG, 0, text.length)
    if (annotations.isEmpty()) return emptyList()
    val markerStyle = style.copy(textAlign = TextAlign.Start, textIndent = TextIndent.None)
    val gap = with(layout.layoutInput.density) { style.fontSize.takeIf { it.isSp }?.toPx() ?: 0f } * MARKER_GAP_EM
    return annotations.filter { it.start < layout.layoutInput.text.length }.map { annotation ->
        val line = layout.getLineForOffset(annotation.start)
        val marker = measurer.measure(annotation.item, markerStyle)
        val edge = layout.justifiedHorizontal(annotation.start, line)
        val rtl = layout.getParagraphDirection(annotation.start) == ResolvedTextDirection.Rtl
        ListMarkerSlot(
            layout = marker,
            left = listMarkerLeft(edge, gap, marker.size.width.toFloat(), rtl),
            baseline = layout.getLineBaseline(line),
        )
    }
}

/** Bord gauche d'une marque large de [width] : avant [edge], le début du texte, ou après lui de droite à gauche. */
internal fun listMarkerLeft(edge: Float, gap: Float, width: Float, rtl: Boolean): Float =
    if (rtl) edge + gap else edge - gap - width

/** Dessine chaque marque à sa place, dans la couleur de son texte. */
internal fun DrawScope.drawListMarkers(slots: List<ListMarkerSlot>) {
    for (slot in slots) {
        drawText(slot.layout, topLeft = Offset(slot.left, slot.baseline - slot.layout.firstBaseline))
    }
}

/** Écart entre la marque et le texte de l'élément, en em. */
private const val MARKER_GAP_EM = 0.5f

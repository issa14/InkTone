package com.inktone.feature.reader.rendering

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Size as CoilSize
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.InlineImage

/** Annotation qui porte le href d'une image en ligne dans un texte construit. */
internal const val INLINE_IMAGE_TAG = "inktone.inlineImage"

/**
 * Ajoute `text[start, end[`, en annotant le caractère de chaque image en ligne de son href et
 * en l'élargissant à environ un em, la place de l'image.
 */
internal fun AnnotatedString.Builder.appendWithInlineImages(text: String, start: Int, end: Int, images: List<InlineImage>) {
    var from = start
    for (image in images) {
        if (image.offset < start || image.offset >= end) continue
        if (image.offset > from) append(text, from, image.offset)
        pushStringAnnotation(INLINE_IMAGE_TAG, image.href)
        withStyle(SpanStyle(letterSpacing = PLACEHOLDER_WIDENING)) { append(text[image.offset]) }
        pop()
        from = image.offset + 1
    }
    if (from < end) append(text, from, end)
}

/** Peintres des images en ligne de [text], une par href ; aucun sans publication. */
@Composable
internal fun rememberInlineImagePainters(text: AnnotatedString, publicationId: String?): Map<String, Painter> {
    val hrefs = remember(text) { text.getStringAnnotations(INLINE_IMAGE_TAG, 0, text.length).map { it.item }.distinct() }
    if (publicationId.isNullOrEmpty() || hrefs.isEmpty()) return emptyMap()
    val context = LocalContext.current
    // Taille d'origine : un peintre jamais dessiné avant chargement attendrait sinon sa taille de dessin.
    return hrefs.associateWith { href ->
        key(href) {
            val request = remember(publicationId) {
                ImageRequest.Builder(context).data(EpubImageKey(publicationId, href)).size(CoilSize.ORIGINAL).build()
            }
            rememberAsyncImagePainter(request)
        }
    }
}

/** Place d'une image en ligne dans la mise en page de son texte : un carré posé sur la ligne de base. */
internal class InlineImageSlot(val href: String, val centerX: Float, val baseline: Float, val side: Float)

/**
 * Places des images en ligne de [layout], d'un em au plus et jamais plus larges que leur
 * caractère. À calculer une fois par mise en page (`drawWithCache`), comme le surlignage.
 */
internal fun inlineImageSlots(text: AnnotatedString, layout: TextLayoutResult): List<InlineImageSlot> {
    val fontSize = layout.layoutInput.style.fontSize
    if (!fontSize.isSp) return emptyList()
    val annotations = text.getStringAnnotations(INLINE_IMAGE_TAG, 0, text.length)
    if (annotations.isEmpty()) return emptyList()
    val em = with(layout.layoutInput.density) { fontSize.toPx() }
    return annotations.filter { it.start < layout.layoutInput.text.length }.map { annotation ->
        val bounds = layout.getPathForRange(annotation.start, annotation.start + 1).getBounds()
        InlineImageSlot(
            href = annotation.item,
            centerX = bounds.center.x,
            baseline = layout.getLineBaseline(layout.getLineForOffset(annotation.start)),
            side = minOf(em, bounds.width),
        )
    }
}

/** Dessine chaque image dans sa place, à ses proportions, par-dessus le texte. */
internal fun DrawScope.drawInlineImages(slots: List<InlineImageSlot>, painters: Map<String, Painter>, filter: ColorFilter? = null) {
    for (slot in slots) {
        val painter = painters[slot.href] ?: continue
        val intrinsic = painter.intrinsicSize
        val scale = if (intrinsic.isSpecified() && intrinsic.width > 0f && intrinsic.height > 0f) {
            minOf(slot.side / intrinsic.width, slot.side / intrinsic.height)
        } else {
            0f
        }
        if (scale == 0f) continue
        val size = Size(intrinsic.width * scale, intrinsic.height * scale)
        translate(slot.centerX - size.width / 2, slot.baseline - size.height) {
            with(painter) { draw(size, colorFilter = filter) }
        }
    }
}

private fun Size.isSpecified(): Boolean = this != Size.Unspecified

/** Ajout à l'espace « chiffre » (environ 0,55 em) pour réserver la largeur d'une figurine. */
private val PLACEHOLDER_WIDENING = 0.45.em

/**
 * Paragraphe portant des images en ligne : aligné à gauche plutôt que justifié. Sur une ligne
 * justifiée, les positions de Compose ignorent l'étirement des espaces, et chaque image
 * glisserait du cumul de ceux qui la précèdent.
 */
internal fun BookBlock.hasInlineImages(): Boolean =
    this is BookBlock.ParagraphBlock && richText.inlineImages.isNotEmpty()

/** Filtre des illustrations du livre, fourni par l'écran du Lecteur : [com.inktone.feature.reader.ThemeColors.imageFilter]. */
val LocalReaderImageFilter = staticCompositionLocalOf<ColorFilter?> { null }

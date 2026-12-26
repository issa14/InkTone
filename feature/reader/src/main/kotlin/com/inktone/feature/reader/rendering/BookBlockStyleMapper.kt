package com.inktone.feature.reader.rendering

import com.inktone.domain.model.BlockDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import com.inktone.domain.model.BlockAlignment
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText

/**
 * Mapping sémantique → visuel pour les [SpanStyles] et [BookBlock].
 *
 * SEUL endroit où la sémantique du domaine devient du visuel Compose.
 * Les autres couches (ReaderScreen, ChapterTextMeasurer) appellent ces
 * fonctions sans jamais interpréter elles-mêmes les styles.
 *
 * ## Règle
 *
 * Aucun autre fichier de `feature/reader` n'importe [SpanStyles] pour
 * faire du mapping visuel. Tout passe par ce mapper.
 */
object BookBlockStyleMapper {

    // ---- Mapping SpanStyles → SpanStyle ----

    /**
     * Convertit un masque [SpanStyles] en [SpanStyle] Compose.
     *
     * Les styles sont cumulatifs : `STRONG | EMPHASIS` produit
     * `SpanStyle(fontWeight = Bold, fontStyle = Italic)`.
     */
    fun spanStyleFor(styles: SpanStyles): SpanStyle {
        if (styles.isEmpty()) return SpanStyle()

        return SpanStyle(
            fontWeight = if (SpanStyles.STRONG in styles) FontWeight.Bold else null,
            fontStyle = if (SpanStyles.EMPHASIS in styles) FontStyle.Italic else null,
            textDecoration = buildTextDecoration(styles),
            baselineShift = buildBaselineShift(styles),
            fontSize = buildFontSize(styles),
            fontFamily = if (SpanStyles.MONOSPACE in styles) FontFamily.Monospace else null,
            // Lien : couleur du texte du thème, signalé par le soulignement. Un bleu
            // fixe sortait de la charte et perdait en contraste sur les thèmes sombres.
        )
    }

    // ---- Mapping BookBlock → TextStyle ----

    /**
     * Style de texte de base pour un [BookBlock].
     *
     * @param block Le bloc à styler.
     * @param baseStyle Le style de base (taille de police, police, couleur
     *   du thème de lecture).
     * @param columnWidthEm largeur du texte en em du style rendu, où se résolvent les retraits
     *   posés en pourcentage ; sans effet sur un bloc qui n'en a pas.
     */
    fun textStyleFor(block: BookBlock, baseStyle: TextStyle, columnWidthEm: Float = 0f): TextStyle {
        val styled = when {
            block is BookBlock.HeadingBlock -> headingStyle(block.level, baseStyle)
            else -> scaled(baseStyle, block.fontScale)
        }
        val aligned = when (block.alignment) {
            BlockAlignment.CENTER -> styled.copy(textAlign = TextAlign.Center)
            BlockAlignment.END -> styled.copy(textAlign = TextAlign.End)
            BlockAlignment.START -> styled
        }
        val directed = textDirectionFor(block)?.let { aligned.copy(textDirection = it) } ?: aligned
        // Les retraits d'un titre sont en em du texte courant ; son style est à sa propre taille.
        val emScale = if (block is BookBlock.HeadingBlock) 1f / headingScale(block.level) else 1f
        return textIndentFor(block, emScale, columnWidthEm)?.let { directed.copy(textIndent = it) } ?: directed
    }

    /** Sens imposé par le livre ; `null` quand le texte en décide. Partagé avec la mesure des pages. */
    fun textDirectionFor(block: BookBlock): TextDirection? = when (block.direction) {
        BlockDirection.LTR -> TextDirection.Ltr
        BlockDirection.RTL -> TextDirection.Rtl
        BlockDirection.AUTO -> null
    }

    /**
     * Retrait de [block] : celui du bloc entier sur toutes ses lignes (liste, définition), plus
     * celui de première ligne ; `null` sans aucun des deux. Partagé par le défilement et la mesure
     * des pages, qui doivent couper les lignes au même endroit. [emScale] convertit les em du bloc
     * en em du style qui porte le paragraphe, quand sa taille est posée par un span (mode Pages) ;
     * [columnWidthEm], largeur du texte en em de ce style, résout les parts en pourcentage.
     */
    fun textIndentFor(block: BookBlock, emScale: Float = 1f, columnWidthEm: Float = 0f): TextIndent? {
        val start = block.startIndentEm * emScale + block.startIndentFraction * columnWidthEm
        val first = block.firstLineIndentEm * emScale + block.firstLineIndentFraction * columnWidthEm
        if (start == 0f && first == 0f) return null
        return TextIndent(firstLine = (start + first).em, restLine = start.em)
    }

    /**
     * Retrait de fin de [block], en em de son propre texte (celui du texte courant pour un titre),
     * [columnWidthEm] étant la largeur du texte dans cette unité ; 0 pour une rangée de tableau, qui
     * a sa propre largeur. Partagé par le
     * défilement et la mesure des pages, qui doivent couper les lignes au même endroit. Borné pour
     * laisser au texte [MIN_TEXT_SHARE] de la largeur, retrait de début compris.
     */
    fun endIndentFor(block: BookBlock, columnWidthEm: Float): Float {
        val end = block.endIndentEm + block.endIndentFraction * columnWidthEm
        if (end <= 0f || (block as? BookBlock.ParagraphBlock)?.tableRow != null) return 0f
        val start = block.startIndentEm + block.startIndentFraction * columnWidthEm
        return end.coerceAtMost((columnWidthEm * (1f - MIN_TEXT_SHARE) - start).coerceAtLeast(0f))
    }

    /** Le retrait de fin est à gauche pour un bloc écrit de droite à gauche, comme le lit le parseur. */
    fun endIndentOnLeft(block: BookBlock): Boolean = block.direction == BlockDirection.RTL

    /** Agrandissement d'un titre de niveau [level] ; partagé avec le mode paginé. */
    fun headingScale(level: Int): Float = when (level) {
        1 -> 1.5f
        2 -> 1.25f
        else -> 1.1f // h3–h6 : légèrement plus grand que le corps
    }

    /**
     * [base] à [scale] fois sa taille, interligne compris : le `lineHeight` du lecteur est absolu,
     * un texte plus grand sous le même interligne ferait se chevaucher ses lignes.
     */
    fun scaled(base: TextStyle, scale: Float): TextStyle =
        if (scale == 1f) base else base.copy(
            fontSize = base.fontSize * scale,
            lineHeight = if (base.lineHeight.isSp) base.lineHeight * scale else base.lineHeight,
        )

    /** Style pour un titre de niveau [level] (1–6). */
    private fun headingStyle(level: Int, base: TextStyle): TextStyle {
        val fontSizeMultiplier = headingScale(level)
        // L'interligne suit la taille : depuis que le style de base porte un
        // `lineHeight` ABSOLU (en sp, réglage utilisateur), grossir la seule
        // police ferait se chevaucher les lignes d'un titre long, qui garderait
        // l'interligne du corps de texte.
        return base.copy(
            fontSize = base.fontSize * fontSizeMultiplier,
            lineHeight = if (base.lineHeight.isSp) base.lineHeight * fontSizeMultiplier else base.lineHeight,
            fontWeight = FontWeight.Bold,
        )
    }

    // ---- Helpers ----

    private fun buildTextDecoration(styles: SpanStyles): TextDecoration? {
        var hasUnderline = false
        var hasLineThrough = false
        if (SpanStyles.INSERTED in styles || SpanStyles.REFERENCE in styles) hasUnderline = true
        if (SpanStyles.DELETED in styles) hasLineThrough = true
        return when {
            hasUnderline && hasLineThrough -> TextDecoration.combine(
                listOf(TextDecoration.Underline, TextDecoration.LineThrough),
            )
            hasUnderline -> TextDecoration.Underline
            hasLineThrough -> TextDecoration.LineThrough
            else -> null
        }
    }

    private fun buildBaselineShift(styles: SpanStyles): BaselineShift? = when {
        SpanStyles.SUPERSCRIPT in styles -> BaselineShift.Superscript
        SpanStyles.SUBSCRIPT in styles -> BaselineShift.Subscript
        else -> null
    }

    private fun buildFontSize(styles: SpanStyles): TextUnit = when {
        SpanStyles.SUPERSCRIPT in styles || SpanStyles.SUBSCRIPT in styles -> SHIFTED_SIZE.em
        else -> TextUnit.Unspecified
    }

    /**
     * Taille propre au livre, à composer avec celle du style de [span]. Celle que le livre donne à un
     * exposant remplace la nôtre au lieu de s'y ajouter, sans descendre sous une taille lisible.
     */
    internal fun sizeWithin(span: Span): Float {
        val isShifted = SpanStyles.SUPERSCRIPT in span.styles || SpanStyles.SUBSCRIPT in span.styles
        return if (isShifted && span.sizeEm < 1f) maxOf(span.sizeEm, MIN_SHIFTED_SIZE) / SHIFTED_SIZE else span.sizeEm
    }

    // ---- Build AnnotatedString (partagé avec ChapterTextMeasurer) ----

    /**
     * Construit un [androidx.compose.ui.text.AnnotatedString] à partir
     * d'un [StyledText] avec ses spans appliqués. Le style de base
     * (taille, couleur) est appliqué au niveau du composable ou du
     * `TextMeasurer`, pas ici.
     */
    internal fun buildAnnotatedString(richText: StyledText, fonts: BookFonts = BookFonts.NONE): androidx.compose.ui.text.AnnotatedString =
        buildAnnotatedString {
            appendStyledText(richText, fonts)
        }

    /**
     * Ajoute [richText] avec ses spans et ses images en ligne ; partagé avec `ChapterTextMeasurer`.
     * Un passage écrit dans une police du livre la reçoit de [fonts] ; la chasse fixe l'emporte,
     * comme le `monospace` qu'un navigateur donne au code.
     */
    internal fun androidx.compose.ui.text.AnnotatedString.Builder.appendStyledText(richText: StyledText, fonts: BookFonts = BookFonts.NONE) {
        val base = length
        val plainText = displayText(richText)
        val images = richText.inlineImages
        var lastEnd = 0
        for (span in richText.spans) {
            if (span.start > lastEnd) {
                appendWithInlineImages(plainText, lastEnd, span.start, images)
            }
            val color = span.color
            if (color != null) pushStringAnnotation(BOOK_COLOR_ANNOTATION_TAG, "%06x".format(color))
            appendLinkable(span.href.takeIf { SpanStyles.REFERENCE in span.styles }) {
                val bookFont = span.fontFamily?.takeIf { SpanStyles.MONOSPACE !in span.styles }?.let { fonts[it] }
                withStyle(spanStyleFor(span.styles).let { if (bookFont != null) it.copy(fontFamily = bookFont) else it }) {
                    // Taille du passage dans son bloc : une taille relative de plus, qui se compose
                    // avec celle d'un exposant ou d'une petite capitale.
                    val size = sizeWithin(span)
                    if (size == 1f) {
                        appendWithInlineImages(plainText, span.start, span.end, images)
                    } else {
                        withStyle(SpanStyle(fontSize = size.em)) { appendWithInlineImages(plainText, span.start, span.end, images) }
                    }
                }
            }
            if (color != null) pop()
            lastEnd = span.end
        }
        if (lastEnd < plainText.length) {
            appendWithInlineImages(plainText, lastEnd, plainText.length, images)
        }
        // Petites capitales : les minuscules, déjà mises en capitales, prennent la taille d'une
        // petite capitale, comme les synthétise un navigateur quand la police n'en a pas.
        for (span in richText.spans) {
            if (SpanStyles.SMALL_CAPS !in span.styles) continue
            var i = span.start
            while (i < span.end) {
                if (!richText.plainText[i].isLowerCase()) { i++; continue }
                val runStart = i
                while (i < span.end && richText.plainText[i].isLowerCase()) i++
                addStyle(SpanStyle(fontSize = SMALL_CAPS_SCALE.em), base + runStart, base + i)
            }
        }
    }

    /**
     * Texte tel qu'affiché : élisions insécables, casse du CSS et petites capitales. Chaque
     * caractère est remplacé par un seul : les offsets restent ceux du livre, que lisent la
     * narration, la sélection et la recherche.
     */
    internal fun displayText(richText: StyledText): String {
        val text = richText.plainText.withUnbreakableElisions()
        val cased = richText.spans.filter { (it.styles.mask and (SpanStyles.CASE_TRANSFORMS + SpanStyles.SMALL_CAPS).mask) != 0 }
        if (cased.isEmpty()) return text
        val chars = text.toCharArray()
        for (span in cased) {
            for (i in span.start until span.end) {
                val c = chars[i]
                chars[i] = when {
                    SpanStyles.UPPERCASE in span.styles || SpanStyles.SMALL_CAPS in span.styles -> c.uppercaseChar()
                    SpanStyles.LOWERCASE in span.styles -> c.lowercaseChar()
                    SpanStyles.CAPITALIZE in span.styles && (i == 0 || !text[i - 1].isLetterOrDigit()) -> c.titlecaseChar()
                    else -> c
                }
            }
        }
        return String(chars)
    }

    /** Taille d'une petite capitale synthétisée, en em : celle d'un navigateur. */
    private const val SMALL_CAPS_SCALE = 0.8f

    /** Part de la largeur que les retraits de début et de fin laissent toujours au texte. */
    private const val MIN_TEXT_SHARE = 0.4f
    private const val SHIFTED_SIZE = 0.7f
    private const val MIN_SHIFTED_SIZE = 0.6f
}

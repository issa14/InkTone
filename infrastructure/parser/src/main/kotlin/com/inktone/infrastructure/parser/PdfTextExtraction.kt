package com.inktone.infrastructure.parser

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.StyledText
import com.inktone.domain.service.SentenceSplitter
import io.legere.pdfiumandroid.PdfPage
import io.legere.pdfiumandroid.PdfTextPage

/**
 * Primitive de bas niveau partagée pour le TEXTE d'une page PDF — pendant exact
 * de [renderToBitmap] pour le rendu (Lot 12, décision actée 13 : un seul point
 * d'appel par API PDFium). Import, lecture et rafraîchissement y passent tous.
 */

/**
 * Page → [Chapter] (page = chapitre, décision actée 4 du Lot 12), paragraphes
 * reconstitués par [layOutPdfText]. Sans bloc ni phrase pour une image scannée.
 *
 * Changer le texte produit décale les positions enregistrées : incrémenter
 * [com.inktone.domain.service.PDF_TEXT_VERSION].
 */
internal fun PdfPage.toChapter(pageIndex: Int, language: ContentLanguage): Chapter =
    pdfChapter(pageIndex, layOutPdfText(openTextPage().use { it.readLines() }), language)

/**
 * Pour chaque caractère du texte de la page (`Chapter.plainText`), l'index PDFium
 * dont il vient ; -1 pour un saut de bloc ou une espace insérée entre deux lignes.
 * Même découpage que [toChapter] : les offsets d'un `Locator` y désignent les mêmes
 * caractères.
 */
internal fun pdfTextRawIndices(blocks: List<MappedPdfTextBlock>): IntArray {
    val indices = ArrayList<Int>()
    blocks.forEachIndexed { index, mapped ->
        if (index > 0) indices += -1
        mapped.rawIndices.forEach { indices += it }
    }
    return indices.toIntArray()
}

internal fun pdfChapter(pageIndex: Int, textBlocks: List<PdfTextBlock>, language: ContentLanguage): Chapter {
    val blocks = mutableListOf<BookBlock>()
    val sentences = mutableListOf<Sentence>()
    var offset = 0
    textBlocks.forEachIndexed { blockIndex, block ->
        val range = offset until offset + block.text.length
        val styled = StyledText.plain(block.text)
        blocks += if (block.isHeading) {
            BookBlock.HeadingBlock(level = HEADING_LEVEL, richText = styled, globalOffsetRange = range)
        } else {
            BookBlock.ParagraphBlock(richText = styled, globalOffsetRange = range)
        }
        SentenceSplitter.split(block.text, language).forEach { (text, start, end) ->
            sentences += Sentence(
                index = sentences.size, text = text,
                startOffset = offset + start, endOffset = offset + end, blockIndex = blockIndex,
            )
        }
        // Un saut de ligne entre deux blocs, comme le comble `Chapter.plainText`.
        offset += block.text.length + 1
    }
    return Chapter(
        index = pageIndex,
        href = pageHref(pageIndex),
        title = null,
        content = ChapterContent.Rich(blocks = blocks),
        sentences = sentences,
    )
}

/** Lignes visuelles de la page. Trois appels natifs par ligne, jamais par caractère. */
internal fun PdfTextPage.readLines(): List<PdfTextLine> {
    val charCount = textPageCountChars()
    if (charCount <= 0) return emptyList()
    val text = textPageGetText(0, charCount) ?: return emptyList()
    // Caractères hors du plan de base : les index du texte ne sont plus ceux de
    // PDFium, les positions seraient fausses. Le texte seul reste exact.
    val hasGeometry = text.length == charCount
    val lines = mutableListOf<PdfTextLine>()
    var start = 0
    while (start < text.length) {
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val first = (start until end).firstOrNull { !text[it].isWhitespace() }
        if (first != null) {
            val last = (end - 1 downTo first).first { !text[it].isWhitespace() }
            val content = text.substring(first, last + 1)
            val firstBox = if (hasGeometry) textPageGetCharBox(first) else null
            val lastBox = if (hasGeometry) textPageGetCharBox(last) else null
            lines += if (firstBox != null && lastBox != null) {
                PdfTextLine(
                    content, firstBox.left, lastBox.right, (firstBox.top + firstBox.bottom) / 2f,
                    getFontSize(first).toFloat(), rawStart = first,
                )
            } else {
                PdfTextLine(content, 0f, 0f, 0f, 0f)
            }
        }
        start = end + 1
    }
    return lines
}

private const val HEADING_LEVEL = 2

/**
 * Coquille d'une page non encore extraite — `blocks` et `sentences` vides,
 * exactement comme une coquille de chapitre EPUB issue de
 * `ReadiumPublicationParser.parseLazy`. C'est ce vide qui déclenche le
 * chargement paresseux côté lecteur (`loadChapterContentIfNeeded`).
 */
internal fun pageShell(pageIndex: Int): Chapter = Chapter(
    index = pageIndex,
    href = pageHref(pageIndex),
    title = null,
    content = ChapterContent.Rich(blocks = emptyList()),
    sentences = emptyList(),
)

/**
 * Seule fabrique du href d'une page — `page-N`. Un PDF n'a pas de ressource
 * d'archive à adresser : ce href est un identifiant de position, jamais un
 * chemin. [pageIndexOf] en est l'inverse exact.
 */
internal fun pageHref(pageIndex: Int): String = "page-$pageIndex"

/** Inverse de [pageHref] ; `null` si [href] n'est pas un href de page PDF. */
internal fun pageIndexOf(href: String): Int? = href.removePrefix("page-").toIntOrNull()

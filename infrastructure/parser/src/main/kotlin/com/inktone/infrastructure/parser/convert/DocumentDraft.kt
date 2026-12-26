package com.inktone.infrastructure.parser.convert

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

/** Livre tiré d'un document, avant son écriture en EPUB. [body] tient tout le texte, en HTML simple, hors [notes]. */
internal class DocumentDraft(
    val body: Element = Element("body"),
    /** Notes, un paragraphe d'ancre propre chacune : écrites hors du fil de lecture, elles s'ouvrent en fenêtre. */
    val notes: Element? = null,
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val language: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    val subjects: List<String> = emptyList(),
    val series: String? = null,
    val seriesIndex: Float? = null,
    /** Images du document par nom de fichier, que le corps désigne par `images/<nom>`. */
    val images: Map<String, ByteArray> = emptyMap(),
    val coverImage: String? = null,
    /** Chapitres déjà découpés par le document, à la place de [body]. */
    val chapters: DraftChapters? = null,
    /** Feuilles de style du document par nom de fichier ; chaque chapitre cite les siennes. */
    val styleSheets: Map<String, String> = emptyMap(),
    /** Un livre se découpe toujours à ses titres ; un document court se lit d'un seul tenant. */
    val isBook: Boolean = false,
)

/** Entrée du sommaire : le titre [anchor] du fichier [chapter], de niveau 1 à 3. */
internal data class DraftHeading(val title: String, val level: Int, val chapter: Int, val anchor: String)

internal class DraftChapters(
    val chapters: List<List<Node>>,
    val headings: List<DraftHeading>,
    /** Feuilles de style de chaque chapitre, dans l'ordre ; vide si le document n'en a pas. */
    val styleSheets: List<List<String>> = emptyList(),
)

/**
 * Coupe le corps à ses titres de niveau 1 et 2, et à défaut tous les [MAX_CHAPTER_CHARS] caractères :
 * un fichier unique de la taille d'un roman serait mesuré d'un bloc à chaque ouverture. Un titre de
 * partie reste avec le premier chapitre qui le suit.
 */
internal fun DocumentDraft.splitIntoChapters(): DraftChapters {
    chapters?.let { known -> return if (known.headings.isEmpty()) DraftChapters(known.chapters, headingsOf(known.chapters), known.styleSheets) else known }
    val splitsAtHeadings = isBook || body.text().length > SHORT_DOCUMENT_CHARS

    val chapters = mutableListOf<MutableList<Node>>(mutableListOf())
    var length = 0
    var hasText = false
    for (node in body.childNodes().toList()) {
        val level = (node as? Element)?.headingLevel()
        val textLength = (node as? Element)?.text()?.length ?: 0
        val startsChapter = splitsAtHeadings && level != null && level <= SPLIT_LEVEL && hasText
        if (startsChapter || (length > 0 && length + textLength > MAX_CHAPTER_CHARS)) {
            chapters += mutableListOf<Node>()
            length = 0
            hasText = false
        }
        chapters.last() += node
        length += textLength
        if (level == null && (textLength > 0 || (node as? Element)?.selectFirst("img") != null)) hasText = true
    }
    chapters.removeAll { nodes -> nodes.none { it is Element && (it.hasText() || it.normalName() == "img" || it.selectFirst("img") != null) } }

    return DraftChapters(chapters, headingsOf(chapters))
}

private fun headingsOf(chapters: List<List<Node>>): List<DraftHeading> =
    chapters.flatMapIndexed { index, nodes ->
        nodes.filterIsInstance<Element>().flatMap { it.select("h1, h2, h3") }.filter { it.hasText() }.mapIndexed { rank, heading ->
            if (heading.id().isEmpty()) heading.id("titre-$index-$rank")
            DraftHeading(heading.text(), heading.headingLevel()!!, index, heading.id())
        }
    }

private fun Element.headingLevel(): Int? =
    normalName().takeIf { it.length == 2 && it[0] == 'h' && it[1] in '1'..'6' }?.let { it[1] - '0' }

private const val SPLIT_LEVEL = 2
private const val SHORT_DOCUMENT_CHARS = 30_000
private const val MAX_CHAPTER_CHARS = 120_000

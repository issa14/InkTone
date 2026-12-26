package com.inktone.infrastructure.parser.convert

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.util.Base64

/** FictionBook 2 : sections imbriquées, notes dans un corps à part, images en base64 à la fin du fichier. */
internal fun fb2Draft(xml: ByteArray): DocumentDraft? {
    val book = Jsoup.parse(xml.inputStream(), null, "", Parser.xmlParser()).selectFirst("FictionBook") ?: return null
    val images = mutableMapOf<String, ByteArray>()
    val imageNames = mutableMapOf<String, String>()
    book.children().filter { it.tagName() == "binary" }.forEach { binary ->
        val extension = when (binary.attr("content-type").substringAfter('/').lowercase()) {
            "png" -> "png"
            "gif" -> "gif"
            "webp" -> "webp"
            else -> "jpg"
        }
        val bytes = runCatching { Base64.getMimeDecoder().decode(binary.wholeText()) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@forEach
        val name = "image-${images.size + 1}.$extension"
        images[name] = bytes
        imageNames[binary.id()] = name
    }

    val info = book.selectFirst("description > title-info")
    val sequence = info?.childNamed("sequence")
    val body = Element("body")
    val notes = Element("div")
    val converter = Fb2Converter(imageNames)
    book.children().filter { it.tagName() == "body" }.forEachIndexed { index, source ->
        // Sans ancre, rien n'y renvoie : c'est une annexe à lire, pas des notes.
        val holdsNotes = index > 0 && source.attr("name").isNotEmpty() && source.selectFirst("section[id]") != null
        if (holdsNotes) converter.appendNotes(source, notes) else converter.appendSection(source, body, level = 0)
    }
    return DocumentDraft(
        body = body,
        notes = notes,
        title = info?.childNamed("book-title")?.text(),
        authors = info?.children().orEmpty().filter { it.tagName() == "author" }.map { author ->
            listOf("first-name", "middle-name", "last-name").mapNotNull { author.childNamed(it)?.text()?.trim()?.takeIf(String::isNotEmpty) }
                .joinToString(" ").ifEmpty { author.childNamed("nickname")?.text().orEmpty() }
        }.filter { it.isNotEmpty() },
        language = info?.childNamed("lang")?.text(),
        description = info?.childNamed("annotation")?.text()?.takeIf { it.isNotBlank() },
        publisher = book.selectFirst("description > publish-info > publisher")?.text()?.takeIf { it.isNotBlank() },
        series = sequence?.attr("name")?.takeIf { it.isNotBlank() },
        seriesIndex = sequence?.attr("number")?.toFloatOrNull(),
        images = images,
        coverImage = info?.childNamed("coverpage")?.childNamed("image")?.let { imageNames[it.target()] },
        isBook = true,
    )
}

private class Fb2Converter(private val imageNames: Map<String, String>) {

    /** Verse [section] à plat dans [out] : c'est le niveau de ses titres qui porte la hiérarchie. */
    fun appendSection(section: Element, out: Element, level: Int) {
        val anchor = section.id()
        val firstNew = out.childNodeSize()
        for (child in section.children()) {
            when (child.tagName()) {
                "section" -> appendSection(child, out, minOf(level + 1, MAX_LEVEL))
                "title" -> out.appendChild(title(child, maxOf(level, 1)))
                else -> appendBlock(child, out)
            }
        }
        val first = out.childNodes().drop(firstNew).filterIsInstance<Element>().firstOrNull() ?: return
        if (anchor.isEmpty()) return
        if (first.id().isEmpty()) first.id(anchor) else first.prependElement("span").id(anchor)
    }

    /** Un seul paragraphe par note : la fenêtre du Lecteur montre le premier bloc de l'ancre. */
    fun appendNotes(source: Element, out: Element) {
        source.select("section[id]").forEach { note ->
            val paragraph = out.appendElement("p").id(note.id())
            note.children().filter { it.tagName() != "section" }.forEachIndexed { index, block ->
                if (index > 0) paragraph.append(if (block.previousElementSibling()?.tagName() == "title") " " else "<br>")
                appendInline(block, paragraph)
            }
        }
    }

    private fun title(title: Element, level: Int): Element {
        val heading = Element("h$level")
        title.children().filter { it.tagName() == "p" }.forEachIndexed { index, line ->
            if (index > 0) heading.appendElement("br")
            appendInline(line, heading)
        }
        return heading
    }

    private fun appendBlock(block: Element, out: Element) {
        val target: Element = when (block.tagName()) {
            "p", "v" -> Element("p").also { appendInline(block, it) }
            "subtitle" -> Element("h4").also { appendInline(block, it) }
            "text-author", "date" -> Element("p").attr("style", "text-align: right").also { appendInline(block, it.appendElement("em")) }
            "empty-line" -> Element("p").text("\u00A0")
            "image" -> image(block) ?: return
            "stanza" -> Element("p").also { verse ->
                block.children().filter { it.tagName() == "v" }.forEachIndexed { index, line ->
                    if (index > 0) verse.appendElement("br")
                    appendInline(line, verse)
                }
            }
            "title" -> paragraph(block, "strong")
            "epigraph", "cite", "poem", "annotation" -> Element("blockquote").also { quote -> block.children().forEach { appendBlock(it, quote) } }
            "table" -> Element("table").also { table ->
                block.select("tr").forEach { row ->
                    val target = table.appendElement("tr")
                    row.children().filter { it.tagName() == "td" || it.tagName() == "th" }.forEach { cell ->
                        val out2 = target.appendElement(cell.tagName())
                        listOf("colspan", "rowspan").forEach { if (cell.hasAttr(it)) out2.attr(it, cell.attr(it)) }
                        appendInline(cell, out2)
                    }
                }
            }
            else -> return
        }
        if (block.id().isNotEmpty() && target.id().isEmpty()) target.id(block.id())
        out.appendChild(target)
    }

    private fun paragraph(lines: Element, style: String): Element {
        val paragraph = Element("p")
        val styled = paragraph.appendElement(style)
        lines.children().filter { it.tagName() == "p" }.forEachIndexed { index, line ->
            if (index > 0) styled.appendText(" ")
            appendInline(line, styled)
        }
        return paragraph
    }

    private fun appendInline(source: Node, out: Element) {
        for (node in source.childNodes()) {
            when (node) {
                is TextNode -> out.appendText(node.wholeText)
                is Element -> when (node.tagName()) {
                    "strong", "sub", "sup", "code" -> appendInline(node, out.appendElement(node.tagName()))
                    "emphasis" -> appendInline(node, out.appendElement("em"))
                    "strikethrough" -> appendInline(node, out.appendElement("s"))
                    "a" -> {
                        val link = out.appendElement("a").attr("href", node.href())
                        if (node.attr("type") == "note") link.attr("epub:type", "noteref")
                        appendInline(node, link)
                    }
                    "image" -> image(node)?.let { out.appendChild(it) }
                    else -> appendInline(node, out)
                }
            }
        }
    }

    private fun image(source: Element): Element? =
        imageNames[source.target()]?.let { Element("img").attr("src", "images/$it").attr("alt", source.attr("alt")) }
}

/** Le préfixe de l'attribut (`l:`, `xlink:`) est au choix de chaque fichier. */
private fun Element.href(): String = attributes().firstOrNull { it.key.substringAfter(':') == "href" }?.value.orEmpty()

private fun Element.target(): String = href().removePrefix("#")

private fun Element.childNamed(name: String): Element? = children().firstOrNull { it.tagName() == name }

private const val MAX_LEVEL = 6

package com.inktone.infrastructure.parser.convert

import com.inktone.infrastructure.parser.decodeText
import org.commonmark.Extension
import org.commonmark.ext.footnotes.FootnotesExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.safety.Safelist
import java.util.Base64

/** Page web enregistrée : son texte et ses images intégrées, sans mise en page ni script. */
internal fun htmlDraft(bytes: ByteArray): DocumentDraft {
    val declared = Jsoup.parse(bytes.inputStream(), null, "")
    // Sans encodage déclaré, jsoup lit de l'UTF-8 : une page ancienne y perdrait ses accents.
    val document = if (declared.text().contains('\uFFFD')) Jsoup.parse(decodeText(bytes)) else declared
    return draftOf(
        document,
        title = document.title().takeIf { it.isNotBlank() },
        author = document.selectFirst("meta[name=author]")?.attr("content"),
        description = document.selectFirst("meta[name=description]")?.attr("content"),
        language = document.selectFirst("html")?.attr("lang"),
    )
}

/** Markdown (CommonMark, tableaux, texte barré et notes), avec l'en-tête YAML qu'écrivent les éditeurs. */
internal fun markdownDraft(bytes: ByteArray): DocumentDraft {
    val text = decodeText(bytes)
    val header = FRONT_MATTER.find(text)
    val fields = header?.groupValues?.get(1).orEmpty().lines().mapNotNull { line ->
        val separator = line.indexOf(':')
        if (separator <= 0 || line[0].isWhitespace()) null
        else line.substring(0, separator).trim().lowercase() to line.substring(separator + 1).trim().trim('"', '\'')
    }.toMap()
    val html = MARKDOWN_RENDERER.render(MARKDOWN_PARSER.parse(if (header != null) text.substring(header.range.last + 1) else text))
    val document = Jsoup.parse(html)
    return draftOf(
        document,
        title = fields["title"]?.takeIf { it.isNotBlank() } ?: document.selectFirst("h1")?.text(),
        author = fields["author"],
        description = fields["description"],
        language = fields["lang"] ?: fields["language"],
    )
}

private fun draftOf(document: Document, title: String?, author: String?, description: String?, language: String?): DocumentDraft {
    val images = mutableMapOf<String, ByteArray>()
    document.select("img").forEach { image ->
        val data = DATA_IMAGE.find(image.attr("src"))
        val bytes = data?.let { runCatching { Base64.getMimeDecoder().decode(it.groupValues[2]) }.getOrNull() }
        if (bytes == null) {
            // Image distante ou voisine du fichier, hors d'atteinte : son texte de remplacement en tient lieu.
            image.replaceWith(Element("em").text(image.attr("alt")))
        } else {
            val name = "image-${images.size + 1}.${data.groupValues[1].lowercase().substringBefore('+')}"
            images[name] = bytes
            image.attr("src", "images/$name")
        }
    }
    val notes = Element("div")
    document.select("section.footnotes li[id]").forEach { note ->
        note.select("a.footnote-backref").remove()
        notes.appendElement("p").id(note.id()).html(note.children().joinToString("<br>") { it.html() })
    }
    document.select("section.footnotes").remove()
    // La liste ne garde que la structure du texte ; les images passées dans le livre reviennent ensuite.
    document.select("nav, footer, [hidden], [aria-hidden=true]").remove()
    document.select("img").forEach { image -> image.replaceWith(Element("span").id(IMAGE_MARK + image.attr("src")).text(IMAGE_MARK)) }
    val body = Jsoup.parse(Jsoup.clean(document.body().html(), "", SAFE_CONTENT, Document.OutputSettings().prettyPrint(false))).body()
    body.select("span[id^=$IMAGE_MARK]").forEach { it.replaceWith(Element("img").attr("src", it.id().removePrefix(IMAGE_MARK))) }
    flatten(body)
    return DocumentDraft(
        body = body,
        notes = notes,
        title = title,
        authors = listOfNotNull(author?.trim()?.takeIf { it.isNotEmpty() }),
        language = language,
        description = description?.trim()?.takeIf { it.isNotEmpty() },
        images = images,
    )
}

/**
 * Déballe les conteneurs de mise en page : les titres se retrouvent au premier niveau, où le livre se
 * découpe. Un conteneur qui n'a que du texte est un paragraphe ; son ancre reste, un renvoi peut la viser.
 */
private fun flatten(body: Element) {
    // Du plus profond au plus haut : le contenu d'un conteneur est déjà à plat quand vient son tour.
    body.select(CONTAINERS).reversed().forEach { container ->
        val holdsBlocks = container.children().any { it.isBlock && it.normalName() != "br" }
        when {
            !holdsBlocks -> if (container.hasText() || container.selectFirst("img") != null) container.tagName("p") else container.unwrap()
            else -> {
                if (container.id().isNotEmpty()) container.children().first()?.let { first ->
                    if (first.id().isEmpty()) first.id(container.id()) else first.prependElement("span").id(container.id())
                }
                container.unwrap()
            }
        }
    }
}

private const val CONTAINERS = "div, section, article, main, header, aside"
private const val IMAGE_MARK = "inktone-image:"

private val SAFE_CONTENT: Safelist = Safelist.relaxed()
    .addTags("s", "del", "ins", "mark", "hr", "figure", "figcaption", "section", "article", "main", "aside", "header", "kbd", "samp", "var")
    .addAttributes(":all", "id")
    .addProtocols("a", "href", "#")

private val DATA_IMAGE = Regex("^data:image/([A-Za-z+]+);base64,(.*)$", RegexOption.DOT_MATCHES_ALL)
private val FRONT_MATTER = Regex("\\A---\\r?\\n(.*?)\\r?\\n---[ \\t]*(?:\\r?\\n|\\z)", RegexOption.DOT_MATCHES_ALL)

private val MARKDOWN_EXTENSIONS: List<Extension> =
    listOf(TablesExtension.create(), StrikethroughExtension.create(), FootnotesExtension.create())
private val MARKDOWN_PARSER: Parser = Parser.builder().extensions(MARKDOWN_EXTENSIONS).build()
private val MARKDOWN_RENDERER: HtmlRenderer = HtmlRenderer.builder().extensions(MARKDOWN_EXTENSIONS).build()

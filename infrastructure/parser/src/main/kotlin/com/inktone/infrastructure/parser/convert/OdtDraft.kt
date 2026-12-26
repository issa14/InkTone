package com.inktone.infrastructure.parser.convert

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/** Document OpenDocument (LibreOffice). [parts] sont les fichiers de l'archive par chemin. */
internal fun odtDraft(parts: Map<String, ByteArray>): DocumentDraft? {
    val content = parts["content.xml"]?.xml() ?: return null
    val text = content.selectFirst("office|text") ?: return null
    val converter = OdtConverter(content, parts)
    val body = Element("body")
    converter.appendBlocks(text, body)
    val meta = parts["meta.xml"]?.xml()
    fun properties(name: String) = meta?.getElementsByTag(name).orEmpty().map { it.text().trim() }.filter { it.isNotEmpty() }
    return DocumentDraft(
        body = body,
        notes = converter.notes.toElement(),
        title = properties("dc:title").firstOrNull() ?: converter.documentTitle,
        authors = (properties("meta:initial-creator").ifEmpty { properties("dc:creator") }).take(1),
        language = properties("dc:language").firstOrNull(),
        description = properties("dc:description").firstOrNull(),
        subjects = properties("meta:keyword"),
        images = converter.images,
    )
}

private class OdtConverter(content: Element, private val parts: Map<String, ByteArray>) {

    val images = linkedMapOf<String, ByteArray>()
    val notes = DraftNotes("odt-note")
    var documentTitle: String? = null
        private set

    private val documents = listOfNotNull(parts["styles.xml"]?.xml(), content)
    private val styles: Map<Pair<String, String>, Element> = documents.flatMap { it.getElementsByTag("style:style") }
        .associateBy { it.attr("style:family") to it.attr("style:name") }

    /** Pour chaque liste, ses niveaux décrits : `true` s'il est numéroté, `false` s'il porte une puce. */
    private val listLevels: Map<String, Map<Int, Boolean>> = documents.flatMap { it.getElementsByTag("text:list-style") }
        .associate { list ->
            list.attr("style:name") to list.children().mapNotNull { level ->
                level.attr("text:level").toIntOrNull()?.let { it to (level.tagName() == "text:list-level-style-number" && level.attr("style:num-format").isNotEmpty()) }
            }.toMap()
        }

    /** Un niveau non décrit suit le plus proche au-dessus de lui. */
    private fun isNumbered(style: String, level: Int): Boolean {
        val levels = listLevels[style] ?: return false
        return (level downTo 1).firstNotNullOfOrNull { levels[it] } ?: false
    }

    fun appendBlocks(container: Element, out: Element) {
        for (block in container.children()) {
            when (block.tagName()) {
                "text:p" -> paragraph(block)?.let { out.appendChild(it) }
                "text:h" -> {
                    val level = (block.attr("text:outline-level").toIntOrNull() ?: 1).coerceIn(1, 6)
                    heading(block, "h$level")?.let { out.appendChild(it) }
                }
                "text:list" -> appendList(block, out, level = 1, inheritedStyle = "")
                "table:table" -> out.appendChild(table(block))
                "text:section" -> appendBlocks(block, out)
                "draw:frame", "draw:g", in SHAPES -> out.appendElement("p").also { appendInline(Element("div").appendChild(block.clone()), it, TextFormat()) }.let { if (it.childNodeSize() == 0) it.remove() }
            }
        }
    }

    private fun paragraph(source: Element): Element? {
        val chain = styleChain("paragraph", source)
        // Le style même, pas ceux qui en dérivent ; un style automatique n'est qu'une retouche de son parent,
        // et le nom d'un style prédéfini peut être cité sans être décrit.
        val style = chain.firstOrNull()
        val isAutomatic = style?.parent()?.tagName() == "office:automatic-styles"
        val name = if (isAutomatic) style!!.attr("style:parent-style-name") else source.attr("text:style-name")
        if (name == "Title") return heading(source, "h1")?.also { if (documentTitle == null) documentTitle = it.text() }
        val target = Element("p")
        appendInline(source, target, formatOf(chain, TextFormat()))
        if (!target.hasText() && target.selectFirst("img") == null) return null
        when (chain.firstNotNullOfOrNull { it.child("style:paragraph-properties")?.attr("fo:text-align")?.takeIf { value -> value.isNotEmpty() } }) {
            "center" -> target.attr("style", "text-align: center")
            "end", "right" -> target.attr("style", "text-align: right")
        }
        return target
    }

    /** La graisse d'un titre vient de son niveau : le style du titre lui-même ne s'y ajoute pas. */
    private fun heading(source: Element, tag: String): Element? =
        Element(tag).also { appendInline(source, it, TextFormat()) }.takeIf { it.hasText() }

    private fun appendList(source: Element, out: Element, level: Int, inheritedStyle: String) {
        val style = source.attr("text:style-name").ifEmpty { inheritedStyle }
        val list = Element(if (isNumbered(style, level)) "ol" else "ul")
        for (item in source.children()) {
            if (item.tagName() != "text:list-item" && item.tagName() != "text:list-header") continue
            val target = list.appendElement("li")
            for (block in item.children()) {
                if (block.tagName() == "text:list") {
                    appendList(block, target, level + 1, style)
                } else {
                    appendBlocks(Element("div").apply { appendChild(block.clone()) }, target)
                }
            }
            val children = target.children()
            when {
                // Des titres numérotés à travers une liste restent des titres, hors d'elle.
                children.isNotEmpty() && children.all { it.normalName().matches(HEADING) } -> {
                    children.forEach { out.appendChild(it) }
                    target.remove()
                }
                target.childNodeSize() == 0 -> target.remove()
                children.count { it.normalName() == "p" } == 1 -> children.first { it.normalName() == "p" }.unwrap()
            }
        }
        if (list.childrenSize() > 0) out.appendChild(list)
    }

    private fun table(source: Element): Element = Element("table").also { appendRows(source, it, "td") }

    private fun appendRows(source: Element, table: Element, cellTag: String) {
        for (node in source.children()) {
            when (node.tagName()) {
                "table:table-header-rows" -> appendRows(node, table, "th")
                "table:table-rows", "table:table-row-group" -> appendRows(node, table, cellTag)
                "table:table-row" -> {
                    val row = table.appendElement("tr")
                    node.childrenNamed("table:table-cell").forEach { cell ->
                        val target = row.appendElement(cellTag)
                        cell.attr("table:number-columns-spanned").toIntOrNull()?.takeIf { it > 1 }?.let { target.attr("colspan", "$it") }
                        cell.attr("table:number-rows-spanned").toIntOrNull()?.takeIf { it > 1 }?.let { target.attr("rowspan", "$it") }
                        appendBlocks(cell, target)
                        target.unwrapSingleParagraph()
                    }
                }
            }
        }
    }

    private fun appendInline(source: Element, out: Element, format: TextFormat) {
        for (node in source.childNodes()) {
            if (node is TextNode) {
                val text = node.wholeText.replace(SPACES, " ")
                if (text.isNotEmpty()) format.openIn(out).appendText(text)
                continue
            }
            if (node !is Element) continue
            when (node.tagName()) {
                "text:span" -> {
                    val style = styleChain("text", node)
                    if (style.none { it.child("style:text-properties")?.attr("text:display") == "none" }) appendInline(node, out, formatOf(style, format))
                }
                "text:a" -> appendInline(node, out, format.copy(link = node.attr("xlink:href").takeIf { it.isNotEmpty() }?.substringBefore("|outline")))
                "text:s", "text:tab" -> out.appendText(" ")
                "text:line-break" -> out.appendElement("br")
                "text:bookmark", "text:bookmark-start", "text:reference-mark-start" ->
                    node.attr("text:name").takeIf { it.isNotEmpty() }?.let { out.appendElement("span").id(it) }
                "text:note" -> appendNote(node, out)
                "draw:frame" -> appendFrame(node, out, format)
                in SHAPES -> appendLines(node, out, format)
                "draw:a", "draw:g", "text:ruby", "text:ruby-base", "text:meta", "text:meta-field" -> appendInline(node, out, format)
                in IGNORED_INLINE -> Unit
                // Champs (date, numéro de chapitre, renvoi) : leur valeur est leur texte.
                else -> if (node.tagName().startsWith("text:")) appendInline(node, out, format)
            }
        }
    }

    private fun appendNote(note: Element, out: Element) {
        val body = note.child("text:note-body") ?: return
        val target = notes.cite(out)
        body.childrenNamed("text:p").forEachIndexed { rank, line ->
            if (rank > 0) target.appendElement("br")
            appendInline(line, target, TextFormat())
        }
    }

    private fun appendFrame(frame: Element, out: Element, format: TextFormat) {
        // Plusieurs rendus du même dessin se suivent parfois : le premier que l'EPUB sait afficher.
        val image = frame.childrenNamed("draw:image").firstNotNullOfOrNull { image ->
            val path = image.attr("xlink:href").removePrefix("./")
            val name = path.substringAfterLast('/')
            parts[path]?.takeIf { imageType(name) != null }?.let { name to it }
        }
        if (image != null) {
            images[image.first] = image.second
            val description = frame.child("svg:desc") ?: frame.child("svg:title")
            out.appendElement("img").attr("src", "images/${image.first}").attr("alt", description?.text().orEmpty())
        }
        // Cadre de texte, qui porte souvent une image et sa légende.
        frame.child("draw:text-box")?.let { appendLines(it, out, format) }
    }

    private fun appendLines(holder: Element, out: Element, format: TextFormat) {
        holder.childrenNamed("text:p").filter { it.childNodeSize() > 0 }.forEach { line ->
            if (out.childNodeSize() > 0) out.appendElement("br")
            appendInline(line, out, format)
        }
    }

    private fun styleChain(family: String, source: Element): List<Element> =
        generateSequence(styles[family to source.attr("text:style-name")]) { styles[family to it.attr("style:parent-style-name")] }.take(MAX_STYLE_DEPTH).toList()

    /** [base] retouché par la [chain] de styles, du plus général au plus précis. */
    private fun formatOf(chain: List<Element>, base: TextFormat): TextFormat =
        chain.asReversed().mapNotNull { it.child("style:text-properties") }.fold(base) { format, properties ->
            fun value(name: String) = properties.attr(name).takeIf { it.isNotEmpty() }
            format.copy(
                bold = value("fo:font-weight")?.let { it == "bold" || (it.toIntOrNull() ?: 0) >= 600 } ?: format.bold,
                italic = value("fo:font-style")?.let { it != "normal" } ?: format.italic,
                underline = value("style:text-underline-style")?.let { it != "none" } ?: format.underline,
                strike = value("style:text-line-through-style")?.let { it != "none" } ?: format.strike,
                raised = value("style:text-position")?.let(::raisedOf) ?: format.raised,
            )
        }

    private fun raisedOf(position: String): Boolean? = when {
        position.startsWith("super") -> true
        position.startsWith("sub") || position.startsWith("-") -> false
        else -> (position.substringBefore('%').toFloatOrNull() ?: 0f).let { if (it > 0f) true else null }
    }
}

private fun ByteArray.xml(): Element = Jsoup.parse(inputStream(), null, "", Parser.xmlParser())

private fun Element.child(name: String): Element? = children().firstOrNull { it.tagName() == name }

private fun Element.childrenNamed(name: String): List<Element> = children().filter { it.tagName() == name }

private val IGNORED_INLINE = setOf("office:annotation", "office:annotation-end", "text:ruby-text", "text:tracked-changes", "text:note-citation", "text:soft-page-break")
private val SHAPES = setOf("draw:custom-shape", "draw:rect", "draw:ellipse", "draw:circle", "draw:polygon", "draw:path", "draw:caption")
private val HEADING = Regex("h[1-6]")
private val SPACES = Regex("[ \\t\\r\\n]+")
private const val MAX_STYLE_DEPTH = 10

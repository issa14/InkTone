package com.inktone.infrastructure.parser.convert

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** Document Word : titres, listes, tableaux, images et notes. [parts] sont les fichiers de l'archive par chemin. */
internal fun docxDraft(parts: Map<String, ByteArray>): DocumentDraft? {
    val content = parts["word/document.xml"]?.xml()?.selectFirst("w|body") ?: return null
    val core = parts["docProps/core.xml"]?.xml()
    val converter = DocxConverter(parts)
    val body = Element("body")
    converter.appendBlocks(content, body)
    fun property(name: String) = core?.getElementsByTag(name)?.firstOrNull()?.text()?.trim()?.takeIf { it.isNotEmpty() }
    return DocumentDraft(
        body = body,
        notes = converter.notes(),
        title = property("dc:title") ?: converter.documentTitle,
        authors = property("dc:creator")?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
        language = property("dc:language"),
        description = property("dc:description"),
        subjects = listOfNotNull(property("dc:subject")),
        images = converter.images,
    )
}

private class DocxConverter(private val parts: Map<String, ByteArray>) {

    val images = linkedMapOf<String, ByteArray>()
    var documentTitle: String? = null
        private set

    private val relations: Map<String, String> = parts["word/_rels/document.xml.rels"]?.xml()
        ?.getElementsByTag("Relationship")?.associate { it.attr("Id") to it.attr("Target") }.orEmpty()
    private val styles: Map<String, Element> = parts["word/styles.xml"]?.xml()
        ?.getElementsByTag("w:style")?.associateBy { it.attr("w:styleId") }.orEmpty()

    /** Format de puce de chaque niveau de chaque liste : `bullet`, `decimal`, `lowerRoman`… */
    private val listFormats: Map<Pair<String, Int>, String> = buildMap {
        val numbering = parts["word/numbering.xml"]?.xml() ?: return@buildMap
        val abstracts = numbering.getElementsByTag("w:abstractNum").associateBy { it.attr("w:abstractNumId") }
        numbering.getElementsByTag("w:num").forEach { num ->
            abstracts[num.child("w:abstractNumId")?.value()]?.childrenNamed("w:lvl")?.forEach { level ->
                put(num.attr("w:numId") to (level.attr("w:ilvl").toIntOrNull() ?: 0), level.child("w:numFmt")?.value() ?: "bullet")
            }
        }
    }
    private val noteTexts: Map<String, Element> = listOf("footnote", "endnote").flatMap { kind ->
        parts["word/${kind}s.xml"]?.xml()?.getElementsByTag("w:$kind").orEmpty()
            .filter { it.attr("w:type").isEmpty() }.map { "$kind-${it.attr("w:id")}" to it }
    }.toMap()
    private val citedNotes = linkedSetOf<String>()

    fun appendBlocks(container: Element, out: Element) {
        val lists = OpenLists()
        for (block in container.children()) {
            when (block.tagName()) {
                "w:p" -> {
                    val item = listLevel(block)
                    if (item == null) {
                        lists.close()
                        paragraph(block)?.let { out.appendChild(it) }
                    } else {
                        appendRuns(block, lists.appendItem(item.first, item.second, out))
                    }
                }
                "w:tbl" -> {
                    lists.close()
                    out.appendChild(table(block))
                }
                // Le sommaire du document ferait double emploi avec celui du livre.
                "w:sdt" -> if (!block.isTableOfContents()) block.child("w:sdtContent")?.let { appendBlocks(it, out) }
                "w:ins", "w:moveTo", "w:customXml" -> appendBlocks(block, out)
            }
        }
    }

    /** Niveau et balise de la liste du paragraphe, `null` hors liste. Un titre numéroté reste un titre. */
    private fun listLevel(paragraph: Element): Pair<Int, String>? {
        if (headingLevel(paragraph) != null) return null
        val numbering = paragraph.child("w:pPr")?.child("w:numPr") ?: styleChain(paragraph).firstNotNullOfOrNull { it.child("w:pPr")?.child("w:numPr") } ?: return null
        val list = numbering.child("w:numId")?.value()?.takeIf { it != "0" } ?: return null
        val level = numbering.child("w:ilvl")?.value()?.toIntOrNull()?.coerceIn(0, 8) ?: 0
        return level to if (listFormats[list to level] in setOf(null, "bullet", "none")) "ul" else "ol"
    }

    private fun styleChain(paragraph: Element): List<Element> =
        generateSequence(styles[paragraph.child("w:pPr")?.child("w:pStyle")?.value()]) { styles[it.child("w:basedOn")?.value()] }.take(MAX_STYLE_DEPTH).toList()

    /** Niveau du titre d'après son plan ou celui de son style, quel que soit le nom traduit du style. */
    private fun headingLevel(paragraph: Element): Int? {
        val chain = styleChain(paragraph)
        val outline = (listOfNotNull(paragraph.child("w:pPr")) + chain.mapNotNull { it.child("w:pPr") })
            .firstNotNullOfOrNull { it.child("w:outlineLvl")?.value()?.toIntOrNull() }
        if (outline != null) return if (outline in 0..5) outline + 1 else null
        return chain.firstNotNullOfOrNull { HEADING_STYLE.find(it.child("w:name")?.value().orEmpty())?.groupValues?.get(1)?.toInt() }
    }

    private fun paragraph(source: Element): Element? {
        // Le style même, pas ceux qui en dérivent : l'auteur ou la date d'une page de titre s'appuient souvent sur lui.
        val isTitle = styleChain(source).firstOrNull()?.child("w:name")?.value().equals("title", ignoreCase = true)
        val target = Element(if (isTitle) "h1" else headingLevel(source)?.let { "h$it" } ?: "p")
        appendRuns(source, target)
        if (isTitle && documentTitle == null) documentTitle = target.text().takeIf { it.isNotBlank() }
        if (!target.hasText() && target.selectFirst("img") == null) return null
        val alignment = source.child("w:pPr")?.child("w:jc")?.value() ?: styleChain(source).firstNotNullOfOrNull { it.child("w:pPr")?.child("w:jc")?.value() }
        when (alignment) {
            "center" -> target.attr("style", "text-align: center")
            "right", "end" -> target.attr("style", "text-align: right")
        }
        return target
    }

    private fun table(source: Element): Element = Element("table").also { table ->
        source.unwrapped("w:tr").forEach { row ->
            val targetRow = table.appendElement("tr")
            row.unwrapped("w:tc").forEach { cell ->
                val targetCell = targetRow.appendElement("td")
                cell.child("w:tcPr")?.child("w:gridSpan")?.value()?.toIntOrNull()?.takeIf { it > 1 }?.let { targetCell.attr("colspan", it.toString()) }
                appendBlocks(cell, targetCell)
                targetCell.unwrapSingleParagraph()
            }
        }
    }

    private fun appendRuns(source: Element, out: Element) {
        for (node in source.children()) {
            when (node.tagName()) {
                "w:r" -> appendRun(node, out)
                "w:hyperlink" -> {
                    val target = relations[node.attr("r:id")] ?: node.attr("w:anchor").takeIf { it.isNotEmpty() }?.let { "#$it" }
                    appendRuns(node, if (target == null) out else out.appendElement("a").attr("href", target))
                }
                "w:bookmarkStart" -> node.attr("w:name").takeIf { it.isNotEmpty() && !it.startsWith("_GoBack") }?.let { out.appendElement("span").id(it) }
                "w:ins", "w:moveTo", "w:customXml", "w:smartTag", "w:fldSimple" -> appendRuns(node, out)
                "w:sdt" -> node.child("w:sdtContent")?.let { appendRuns(it, out) }
                "m:oMath", "m:oMathPara" -> appendMath(node, out)
            }
        }
    }

    private fun appendRun(run: Element, out: Element) {
        val properties = run.child("w:rPr")
        if (properties.isOn("w:vanish")) return
        var target = out
        if (properties.isOn("w:b")) target = target.appendElement("strong")
        if (properties.isOn("w:i")) target = target.appendElement("em")
        if (properties.isOn("w:strike")) target = target.appendElement("s")
        if (properties?.child("w:u")?.value()?.let { it != "none" } == true && out.normalName() != "a") target = target.appendElement("u")
        when (properties?.child("w:vertAlign")?.value()) {
            "superscript" -> target = target.appendElement("sup")
            "subscript" -> target = target.appendElement("sub")
        }
        appendRunContent(run, target)
        // Un passage sans texte (champ, signet) ne laisse pas de balise vide derrière lui.
        while (target !== out && target.childNodeSize() == 0) target = target.parent()!!.also { target.remove() }
    }

    private fun appendRunContent(run: Element, target: Element) {
        for (node in run.children()) {
            when (node.tagName()) {
                "w:t" -> target.appendText(node.wholeText())
                "w:tab" -> target.appendText(" ")
                "w:noBreakHyphen" -> target.appendText("\u2011")
                "w:br", "w:cr" -> if (node.attr("w:type") != "page") target.appendElement("br")
                "w:drawing", "w:pict", "w:object" -> {
                    appendImages(node, target)
                    appendTextBox(node, target)
                }
                // Deux versions du même dessin : la seconde n'est là que pour les anciens Word.
                "mc:AlternateContent" -> node.child("mc:Choice")?.let { appendRunContent(it, target) }
                "w:footnoteReference" -> appendNoteReference("footnote-${node.attr("w:id")}", target)
                "w:endnoteReference" -> appendNoteReference("endnote-${node.attr("w:id")}", target)
            }
        }
    }

    private fun appendNoteReference(note: String, target: Element) {
        if (note !in noteTexts) return
        citedNotes += note
        val holder = if (target.normalName() == "sup") target else target.appendElement("sup")
        holder.appendElement("a").attr("href", "#$note").attr("epub:type", "noteref").text("${citedNotes.indexOf(note) + 1}")
    }

    private fun appendImages(drawing: Element, target: Element) {
        val references = drawing.getElementsByTag("a:blip").map { it.attr("r:embed") } + drawing.getElementsByTag("v:imagedata").map { it.attr("r:id") }
        references.mapNotNull { relations[it] }.forEach { path ->
            val bytes = parts["word/${path.removePrefix("/word/")}"] ?: return@forEach
            val name = path.substringAfterLast('/')
            if (imageType(name) == null) return@forEach
            images[name] = bytes
            target.appendElement("img").attr("src", "images/$name").attr("alt", drawing.getElementsByTag("wp:docPr").firstOrNull()?.attr("descr").orEmpty())
        }
    }

    /** Équation sur une ligne : une fraction devient `(a+b)/2`, le reste se lit de gauche à droite. */
    private fun appendMath(source: Element, out: Element) {
        fun part(node: Element, name: String, target: Element) = node.child(name)?.let { appendMath(it, target) }
        fun grouped(node: Element, name: String) {
            val isLong = node.child(name)?.getElementsByTag("m:t").orEmpty().sumOf { it.text().length } > 1
            if (isLong) out.appendText("(")
            part(node, name, out)
            if (isLong) out.appendText(")")
        }
        fun symbol(node: Element, properties: String, name: String, default: String) =
            node.child(properties)?.child(name)?.attr("m:val") ?: default
        for (node in source.children()) {
            when (node.tagName()) {
                "m:t" -> out.appendText(node.wholeText())
                "m:f" -> {
                    grouped(node, "m:num")
                    out.appendText("/")
                    grouped(node, "m:den")
                }
                "m:rad" -> {
                    if (node.child("m:deg")?.hasText() == true) part(node, "m:deg", out.appendElement("sup"))
                    out.appendText("\u221A")
                    grouped(node, "m:e")
                }
                "m:sSup", "m:sSub", "m:sSubSup", "m:nary" -> {
                    if (node.tagName() == "m:nary") out.appendText(symbol(node, "m:naryPr", "m:chr", "\u222B")) else part(node, "m:e", out)
                    if (node.child("m:sub")?.hasText() == true) part(node, "m:sub", out.appendElement("sub"))
                    if (node.child("m:sup")?.hasText() == true) part(node, "m:sup", out.appendElement("sup"))
                    if (node.tagName() == "m:nary") part(node, "m:e", out)
                }
                "m:d" -> {
                    out.appendText(symbol(node, "m:dPr", "m:begChr", "("))
                    node.childrenNamed("m:e").forEachIndexed { index, element ->
                        if (index > 0) out.appendText(symbol(node, "m:dPr", "m:sepChr", "|"))
                        appendMath(element, out)
                    }
                    out.appendText(symbol(node, "m:dPr", "m:endChr", ")"))
                }
                else -> appendMath(node, out)
            }
        }
    }

    /** Zones de texte d'un dessin, versées dans le paragraphe qui le porte. */
    private fun appendTextBox(drawing: Element, target: Element) {
        // Une zone posée dans une autre vient avec le paragraphe qui la contient.
        val boxes = drawing.getElementsByTag("w:txbxContent").filter { box -> box.parents().takeWhile { it !== drawing }.none { it.tagName() == "w:txbxContent" } }
        val lines = boxes.flatMap { box ->
            box.children().flatMap { block -> if (block.tagName() == "w:tbl") block.getElementsByTag("w:p") else listOf(block).filter { it.tagName() == "w:p" } }
        }
        lines.forEach { line ->
            if (target.childNodeSize() > 0) target.appendElement("br")
            appendRuns(line, target)
        }
    }

    private fun Element.isTableOfContents(): Boolean =
        child("w:sdtPr")?.child("w:docPartObj")?.child("w:docPartGallery")?.value() == "Table of Contents"

    /** Notes citées, dans l'ordre de leurs appels. */
    fun notes(): Element? {
        if (citedNotes.isEmpty()) return null
        val out = Element("div")
        citedNotes.toList().forEachIndexed { index, note ->
            val paragraph = out.appendElement("p").id(note).appendText("${index + 1}. ")
            noteTexts.getValue(note).childrenNamed("w:p").forEachIndexed { rank, line ->
                if (rank > 0) paragraph.appendElement("br")
                appendRuns(line, paragraph)
            }
        }
        return out
    }
}

private fun ByteArray.xml(): Element = Jsoup.parse(inputStream(), null, "", Parser.xmlParser())

private fun Element.child(name: String): Element? = children().firstOrNull { it.tagName() == name }

private fun Element.childrenNamed(name: String): List<Element> = children().filter { it.tagName() == name }

/** Enfants [name], y compris sous un contrôle de contenu ou une insertion suivie. */
private fun Element.unwrapped(name: String): List<Element> = children().flatMap { child ->
    when (child.tagName()) {
        name -> listOf(child)
        "w:sdt", "w:sdtContent", "w:ins", "w:customXml" -> child.unwrapped(name)
        else -> emptyList()
    }
}

private fun Element.value(): String = attr("w:val")

/** Propriété sans valeur ou à valeur vraie ; `w:val="0"` la retire explicitement. */
private fun Element?.isOn(name: String): Boolean = this?.child(name)?.let { it.value() !in setOf("0", "false", "off") } == true

private val HEADING_STYLE = Regex("^heading ([1-6])$", RegexOption.IGNORE_CASE)
private const val MAX_STYLE_DEPTH = 10

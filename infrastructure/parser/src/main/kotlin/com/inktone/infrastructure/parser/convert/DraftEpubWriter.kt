package com.inktone.infrastructure.parser.convert

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Écrit [draft] en EPUB 3 ; `false` s'il n'a ni texte ni image à montrer. */
internal fun writeEpub(draft: DocumentDraft, fallbackTitle: String, out: OutputStream): Boolean {
    val split = draft.splitIntoChapters()
    if (split.chapters.isEmpty()) return false
    val language = draft.language?.trim()?.takeIf { LANGUAGE_TAG.matches(it) }
    val title = draft.title?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackTitle
    val images = draft.images.filterKeys { imageType(it) != null }
    val notes = draft.notes?.takeIf { it.hasText() }
    linkAcrossFiles(split, notes)

    ZipOutputStream(out).use { zip ->
        // Première entrée, non compressée : c'est à elle qu'un lecteur reconnaît un EPUB.
        val mimetype = "application/epub+zip".toByteArray()
        zip.putNextEntry(
            ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                crc = CRC32().apply { update(mimetype) }.value
            },
        )
        zip.write(mimetype)
        zip.closeEntry()
        fun entry(name: String, content: ByteArray) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(content)
            zip.closeEntry()
        }
        entry("META-INF/container.xml", CONTAINER.toByteArray())
        entry("OEBPS/content.opf", packageDocument(draft, title, language, split.chapters.size, images.keys, hasNotes = notes != null).toByteArray())
        entry("OEBPS/nav.xhtml", navigation(title, split).toByteArray())
        split.chapters.forEachIndexed { index, nodes ->
            val body = Element("body")
            nodes.forEach { body.appendChild(it) }
            body.select("img[src]").filter { it.attr("src").removePrefix("images/") !in images }.forEach { it.remove() }
            if (draft.styleSheets.isEmpty()) body.select("table").attr("style", "margin: 1em 0")
            entry("OEBPS/${chapterFile(index)}", xhtml(title, language, body, split.styleSheets.getOrElse(index) { emptyList() }).toByteArray())
        }
        draft.styleSheets.forEach { (name, css) -> entry("OEBPS/$name", css.toByteArray()) }
        notes?.let { entry("OEBPS/$NOTES_FILE", xhtml(title, language, Element("body").appendChild(it)).toByteArray()) }
        images.forEach { (name, bytes) -> entry("OEBPS/images/$name", bytes) }
    }
    return true
}

/** Un renvoi interne visait une ancre du même document : elle peut être dans un autre fichier désormais. */
private fun linkAcrossFiles(split: DraftChapters, notes: Element?) {
    val files = split.chapters.mapIndexed { index, nodes -> chapterFile(index) to nodes.filterIsInstance<Element>() } +
        listOfNotNull(notes?.let { NOTES_FILE to listOf(it) })
    val fileOf = mutableMapOf<String, String>()
    files.forEach { (file, roots) -> roots.forEach { root -> root.select("[id]").forEach { fileOf.putIfAbsent(it.id(), file) } } }
    files.forEach { (_, roots) ->
        roots.forEach { root ->
            root.select("a[href^=#]").forEach { link ->
                val anchor = link.attr("href").removePrefix("#")
                val file = fileOf[anchor]
                if (file == null) link.removeAttr("href") else link.attr("href", "$file#$anchor")
            }
        }
    }
}

private fun chapterFile(index: Int) = "chapitre-${index + 1}.xhtml"

private fun xhtml(title: String, language: String?, body: Element, styleSheets: List<String> = emptyList()): String {
    val document = Document("")
    document.outputSettings().syntax(Document.OutputSettings.Syntax.xml).escapeMode(Entities.EscapeMode.xhtml).charset(Charsets.UTF_8).prettyPrint(false)
    document.appendChild(body)
    val style = styleSheets.joinToString("") { "<link rel=\"stylesheet\" type=\"text/css\" href=\"${it.escaped()}\"/>" }
    val lang = language?.let { " xml:lang=\"$it\" lang=\"$it\"" }.orEmpty()
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<html xmlns=\"http://www.w3.org/1999/xhtml\" " +
        "xmlns:epub=\"http://www.idpf.org/2007/ops\"$lang><head><title>${title.escaped()}</title>$style</head>${body.outerHtml().replace(NOT_XML_REFERENCE, "")}</html>"
}

private fun navigation(title: String, split: DraftChapters): String = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\">")
    append("<head><title>${title.escaped()}</title></head><body><nav epub:type=\"toc\">")
    val headings = split.headings.ifEmpty { listOf(DraftHeading(title, 1, 0, "")) }
    // Niveaux ouverts, du plus haut au plus profond : un document peut sauter un niveau ou commencer par un h3.
    val open = ArrayDeque<Int>()
    for (heading in headings) {
        while (open.isNotEmpty() && open.last() > heading.level) {
            append("</li></ol>")
            open.removeLast()
        }
        if (open.isNotEmpty() && open.last() == heading.level) {
            append("</li>")
        } else {
            append("<ol>")
            open.addLast(heading.level)
        }
        val anchor = if (heading.anchor.isEmpty()) "" else "#${heading.anchor}"
        append("<li><a href=\"${(chapterFile(heading.chapter) + anchor).escaped()}\">${heading.title.escaped()}</a>")
    }
    repeat(open.size) { append("</li></ol>") }
    append("</nav></body></html>")
}

private fun packageDocument(draft: DocumentDraft, title: String, language: String?, chapterCount: Int, images: Set<String>, hasNotes: Boolean): String = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"id\">")
    append("<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"id\">urn:inktone:${title.hashCode()}</dc:identifier>")
    append("<dc:title>${title.escaped()}</dc:title><dc:language>${language ?: "und"}</dc:language>")
    draft.authors.forEach { append("<dc:creator>${it.escaped()}</dc:creator>") }
    draft.publisher?.let { append("<dc:publisher>${it.escaped()}</dc:publisher>") }
    draft.description?.let { append("<dc:description>${it.escaped()}</dc:description>") }
    draft.subjects.forEach { append("<dc:subject>${it.escaped()}</dc:subject>") }
    draft.series?.let { append("<meta name=\"calibre:series\" content=\"${it.escaped()}\"/>") }
    draft.seriesIndex?.let { append("<meta name=\"calibre:series_index\" content=\"$it\"/>") }
    append("</metadata><manifest><item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>")
    repeat(chapterCount) { append("<item id=\"c$it\" href=\"${chapterFile(it)}\" media-type=\"application/xhtml+xml\"/>") }
    draft.styleSheets.keys.forEachIndexed { index, name -> append("<item id=\"s$index\" href=\"${name.escaped()}\" media-type=\"text/css\"/>") }
    if (hasNotes) append("<item id=\"notes\" href=\"$NOTES_FILE\" media-type=\"application/xhtml+xml\"/>")
    images.forEachIndexed { index, name ->
        val cover = if (name == draft.coverImage) " properties=\"cover-image\"" else ""
        append("<item id=\"i$index\" href=\"images/${name.escaped()}\" media-type=\"${imageType(name)}\"$cover/>")
    }
    append("</manifest><spine>")
    repeat(chapterCount) { append("<itemref idref=\"c$it\"/>") }
    if (hasNotes) append("<itemref idref=\"notes\" linear=\"no\"/>")
    append("</spine></package>")
}

private fun String.escaped(): String = Entities.escape(replace(NOT_XML, ""), Document.OutputSettings().escapeMode(Entities.EscapeMode.xhtml).charset(Charsets.UTF_8))
    .replace("\"", "&quot;")

internal fun imageType(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "svg" -> "image/svg+xml"
    else -> null
}

/** Caractères de contrôle, interdits en XML même échappés : un seul rend le fichier illisible. */
private val NOT_XML = Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]")
private val NOT_XML_REFERENCE = Regex("&#x(?:[0-8bcef]|1[0-9a-f]);|${NOT_XML.pattern}")

private const val NOTES_FILE = "notes.xhtml"
private val LANGUAGE_TAG = Regex("[A-Za-z]{2,3}([-_][A-Za-z0-9]{2,8})*")

private const val CONTAINER = "<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">" +
    "<rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>"

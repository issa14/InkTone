package com.inktone.infrastructure.parser.convert

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/** Livre Kindle sans DRM. Un `.mobi` récent contient les deux formats ; l'ancien, complet, suffit alors. */
internal fun kindleDraft(bytes: ByteArray): DocumentDraft {
    val file = KindleFile(bytes)
    return if (file.version >= KF8_VERSION) Kf8Reader(file).read() else MobiReader(file).read()
}

private class TocTarget(val title: String, val level: Int, val position: Int)

/**
 * Les renvois d'un livre Kindle visent une position en octets dans le texte, pas une ancre : chaque
 * position visée en reçoit une, puis le texte se coupe et se lit comme du HTML ordinaire.
 */
private abstract class KindleReader(protected val file: KindleFile) {

    private val images = linkedMapOf<Int, Pair<String, ByteArray>>()

    protected open val styleSheets: Map<String, String> = emptyMap()

    protected open fun styleSheetsOf(part: Document): List<String> = emptyList()

    protected fun draft(parts: List<Document>, toc: List<TocTarget>): DocumentDraft {
        parts.forEach(::adoptImages)
        val chapters = parts.filter { it.body().hasText() || it.body().selectFirst("img") != null }
        val chapterOf = buildMap { chapters.forEachIndexed { index, part -> part.select("a[id^=$ANCHOR]").forEach { putIfAbsent(it.id(), index) } } }
        val headings = toc.mapNotNull { target ->
            val anchor = "$ANCHOR${target.position}"
            chapterOf[anchor]?.let { DraftHeading(target.title, target.level, it, anchor) }
        }
        val cover = file.coverNumber?.let(::imageName)
        return DocumentDraft(
            chapters = DraftChapters(chapters.map { it.body().childNodes().toList() }, headings, chapters.map(::styleSheetsOf)),
            styleSheets = styleSheets,
            title = file.title,
            authors = file.authors,
            publisher = file.publisher,
            description = file.description?.let { Jsoup.parse(it).text() },
            subjects = file.subjects,
            language = file.language,
            images = images.values.associate { it },
            coverImage = cover,
        )
    }

    /** Rang de l'image que désigne une balise, `null` si elle vient d'ailleurs. */
    protected abstract fun imageNumber(image: Element): Int?

    private fun adoptImages(part: Document) {
        // Une couverture en SVG n'est qu'une image dans un cadre.
        part.select("svg").forEach { svg ->
            val image = svg.selectFirst("image")
            if (image == null) svg.remove() else svg.replaceWith(Element("img").attr("src", image.attr("xlink:href").ifEmpty { image.attr("href") }))
        }
        part.select("img").forEach { image ->
            val name = imageNumber(image)?.let(::imageName)
            if (name == null) image.remove() else image.attr("src", "images/$name").removeAttr("recindex")
        }
    }

    private fun imageName(number: Int): String? {
        val known = images[number] ?: file.image(number)?.let { (extension, bytes) -> "image-$number.$extension" to bytes }?.also { images[number] = it }
        return known?.first
    }

    /**
     * Pose une ancre à chaque position visée dans [part], qui commence à [start] dans le livre. Le texte
     * tient un octet par caractère, pour que les positions tombent juste ; une position au milieu d'une
     * balise recule avant elle, et aucune ne précède le corps.
     */
    protected fun withAnchors(part: String, start: Int, positions: List<Int>): String {
        val body = part.indexOf("<body", ignoreCase = true)
        val bodyStart = if (body < 0) 0 else part.indexOf('>', body) + 1
        val out = StringBuilder(part.length + part.length / 8)
        var copied = 0
        positions.distinct().filter { it - start in 0..part.length }
            .map { position ->
                val at = position - start
                val opening = if (at > 0) part.lastIndexOf('<', at - 1) else -1
                val outside = if (opening >= 0 && part.indexOf('>', opening) >= at) opening else at
                position to maxOf(outside, bodyStart)
            }
            .sortedBy { it.second }
            .forEach { (position, at) ->
                out.append(part, copied, at).append("<a id=\"$ANCHOR$position\"></a>")
                copied = at
            }
        return out.append(part, copied, part.length).toString()
    }

    protected fun parse(part: String): Document = Jsoup.parse(String(part.toByteArray(Charsets.ISO_8859_1), file.charset))

    protected companion object {
        const val ANCHOR = "pos-"
    }
}

/** Ancien format : un seul HTML des années 2000, découpé à ses sauts de page. */
private class MobiReader(file: KindleFile) : KindleReader(file) {

    fun read(): DocumentDraft {
        val text = String(file.rawText(), Charsets.ISO_8859_1)
        val index = file.tableOfContents
        val toc = index?.entries.orEmpty().mapNotNull { entry ->
            val title = entry.value(TAG_LABEL)?.let { index?.label(it) } ?: return@mapNotNull null
            TocTarget(title, (entry.value(TAG_LEVEL) ?: 0) + 1, entry.value(TAG_POSITION) ?: return@mapNotNull null)
        }.sortedBy { it.position }
        val links = FILE_POSITION.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }
        val parts = withAnchors(text, start = 0, toc.map { it.position } + links).split(PAGE_BREAK).map(::parse)
        parts.forEach(::modernize)
        val anchors = parts.flatMap { it.select("a[id^=$ANCHOR]") }.associateBy { it.id() }
        toc.forEach { target -> anchors["$ANCHOR${target.position}"]?.let { promoteHeading(it, target) } }
        return draft(parts, toc)
    }

    override fun imageNumber(image: Element): Int? = image.attr("recindex").toIntOrNull()

    /** Mise en page par attributs, propre à ce format, traduite en styles. */
    private fun modernize(part: Document) {
        part.select("a[filepos]").forEach { link ->
            link.attr("href", "#$ANCHOR${link.attr("filepos").toIntOrNull()}").removeAttr("filepos")
        }
        part.select("p, div, blockquote, h1, h2, h3, h4, h5, h6").forEach { block ->
            val styles = listOfNotNull(
                block.attr("align").takeIf { it.isNotEmpty() }?.let { "text-align: $it" },
                block.attr("width").takeIf { LENGTH.matches(it) }?.let { "text-indent: $it" },
                block.attr("height").takeIf { LENGTH.matches(it) }?.let { "margin-top: $it" },
            )
            if (styles.isNotEmpty()) block.attr("style", styles.joinToString("; "))
            listOf("align", "width", "height").forEach(block::removeAttr)
        }
        part.select("p, div, h1, h2, h3, h4, h5, h6").forEach { block ->
            // Un titre n'est souvent qu'un paragraphe écrit en grand : la taille revient au paragraphe entier.
            val size = block.children().singleOrNull()?.takeIf { it.normalName() == "font" && block.ownText().isBlank() }?.let { FONT_SIZES[it.attr("size")] }
            if (size != null) {
                block.attr("style", listOf(block.attr("style"), "font-size: $size").filter { it.isNotEmpty() }.joinToString("; "))
                block.child(0).unwrap()
            }
        }
        part.select("font").forEach { font ->
            val size = FONT_SIZES[font.attr("size")]
            if (size == null) font.unwrap() else font.tagName("span").clearAttributes().attr("style", "font-size: $size")
        }
        part.select("guide, mbp|nu, reference").forEach { it.unwrap() }
    }

    /** Le paragraphe que vise le sommaire, s'il en porte le texte, est un titre. */
    private fun promoteHeading(anchor: Element, target: TocTarget) {
        val block = anchor.nextElementSibling() ?: return
        if (block.normalName() in setOf("p", "div") && block.text().equals(target.title, ignoreCase = true)) {
            block.tagName("h${target.level.coerceIn(1, 6)}")
        }
    }

    private companion object {
        const val TAG_POSITION = 1
        val FILE_POSITION = Regex("filepos=[\"']?(\\d+)", RegexOption.IGNORE_CASE)
        val PAGE_BREAK = Regex("<mbp:pagebreak[^>]*>(?:\\s*</mbp:pagebreak>)?", RegexOption.IGNORE_CASE)
        val LENGTH = Regex("-?[\\d.]+(em|pt|px|%)")
        val FONT_SIZES = mapOf("1" to "0.7em", "2" to "0.85em", "4" to "1.15em", "5" to "1.4em", "6" to "1.7em", "7" to "2em")
    }
}

/** Format des `.azw3` : un EPUB découpé en gabarits et en fragments, avec ses feuilles de style. */
private class Kf8Reader(file: KindleFile) : KindleReader(file) {

    private val flows = file.flows(file.rawText())
    private val fragments = file.fragments?.entries.orEmpty()

    // Les flux après le premier sont des feuilles de style et des dessins SVG ; les fichiers les citent par leur rang.
    override val styleSheets: Map<String, String> = flows.withIndex().drop(1)
        .associate { (number, flow) -> styleSheetName(number) to String(flow, file.charset).replace(FONT_FACE, "").replace(IMPORT, "") }
        .filterValues { it.isNotBlank() && !it.trimStart().startsWith("<") }

    override fun styleSheetsOf(part: Document): List<String> =
        part.select("link[href^=kindle:flow]").mapNotNull { link ->
            FLOW.find(link.attr("href"))?.groupValues?.get(1)?.toIntOrNull(BASE_32)?.let(::styleSheetName)?.takeIf { it in styleSheets }
        }

    private fun styleSheetName(number: Int) = "style-$number.css"

    fun read(): DocumentDraft {
        val assembled = assemble()
        val starts = assembled.runningFold(0) { start, part -> start + part.length }.dropLast(1)
        val index = file.tableOfContents
        val toc = index?.entries.orEmpty().mapNotNull { entry ->
            val title = entry.value(TAG_LABEL)?.let { index?.label(it) } ?: return@mapNotNull null
            val position = positionOf(entry.value(TAG_FRAGMENT) ?: return@mapNotNull null, entry.value(TAG_FRAGMENT, 1) ?: 0)
            TocTarget(title, (entry.value(TAG_LEVEL) ?: 0) + 1, position ?: return@mapNotNull null)
        }.sortedBy { it.position }
        val links = assembled.flatMap { part -> POSITION_LINK.findAll(part).mapNotNull(::linkPosition) }
        val targets = toc.map { it.position } + links
        val parts = assembled.mapIndexed { number, part ->
            // Une position pile entre deux fichiers est le début du second.
            parse(withAnchors(part, starts[number], targets.filter { it < starts[number] + part.length }))
        }
        parts.forEach { part ->
            part.select("a[href^=kindle:pos]").forEach { link ->
                val position = POSITION_LINK.find(link.attr("href"))?.let(::linkPosition)
                if (position == null) link.removeAttr("href") else link.attr("href", "#$ANCHOR$position")
            }
        }
        return draft(parts, toc)
    }

    override fun imageNumber(image: Element): Int? =
        EMBEDDED.find(image.attr("src"))?.groupValues?.get(1)?.toIntOrNull(BASE_32)

    /** Fichiers du livre : chaque gabarit reçoit ses fragments, à la position que chacun annonce. */
    private fun assemble(): List<String> {
        val text = String(flows.first(), Charsets.ISO_8859_1)
        val skeletons = file.skeletons?.entries.orEmpty()
        if (skeletons.isEmpty()) return listOf(text)
        var nextFragment = 0
        return skeletons.map { skeleton ->
            val start = skeleton.value(TAG_FRAGMENT)!!
            var read = start + skeleton.value(TAG_FRAGMENT, 1)!!
            val part = StringBuilder(text.substring(start, read))
            repeat(skeleton.value(TAG_FRAGMENT_COUNT) ?: 0) {
                val fragment = fragments[nextFragment++]
                val length = fragment.value(TAG_FRAGMENT, 1)!!
                part.insert(fragment.name.toInt() - start, text, read, read + length)
                read += length
            }
            part.toString()
        }
    }

    private fun positionOf(fragment: Int, offset: Int): Int? = fragments.getOrNull(fragment)?.name?.toIntOrNull()?.plus(offset)

    private fun linkPosition(link: MatchResult): Int? {
        val (fragment, offset) = link.destructured
        return positionOf(fragment.toIntOrNull(BASE_32) ?: return null, offset.toIntOrNull(BASE_32) ?: return null)
    }

    private companion object {
        const val TAG_FRAGMENT_COUNT = 1
        const val TAG_FRAGMENT = 6
        const val BASE_32 = 32
        val POSITION_LINK = Regex("kindle:pos:fid:([0-9A-Va-v]+):off:([0-9A-Va-v]+)")
        val FLOW = Regex("kindle:flow:([0-9A-Va-v]+)")
        val EMBEDDED = Regex("kindle:embed:([0-9A-Va-v]+)")
        val FONT_FACE = Regex("@font-face\\s*\\{[^}]*\\}", RegexOption.IGNORE_CASE)
        val IMPORT = Regex("@import[^;]*;", RegexOption.IGNORE_CASE)
    }
}

private const val KF8_VERSION = 8
private const val TAG_LABEL = 3
private const val TAG_LEVEL = 4

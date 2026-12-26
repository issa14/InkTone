package com.inktone.infrastructure.parser.convert

import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** Document RTF : titres, styles, listes, tableaux, liens, images PNG et JPEG, notes. */
internal fun rtfDraft(bytes: ByteArray): DocumentDraft? {
    if (!String(bytes, 0, minOf(bytes.size, 16), Charsets.ISO_8859_1).trimStart('\uFEFF', 'ï', '»', '¿', ' ', '\r', '\n').startsWith("{\\rtf")) return null
    return RtfReader(bytes).read()
}

/** Ce que devient le texte d'un groupe. */
private enum class Destination { BODY, SKIP, SHAPE, FONTS, STYLES, LISTS, INFO, INFO_FIELD, LABEL, INSTRUCTION, BOOKMARK, PICTURE }

private data class ParagraphFormat(
    val style: Int = 0,
    val outline: Int? = null,
    val alignment: String? = null,
    val list: Int = 0,
    val listLevel: Int = 0,
    val inTable: Boolean = false,
)

private data class RtfState(
    val destination: Destination = Destination.BODY,
    val text: TextFormat = TextFormat(),
    val hidden: Boolean = false,
    val font: Int? = null,
    val paragraph: ParagraphFormat = ParagraphFormat(),
    /** Caractères de repli qui suivent chaque `\u`. */
    val fallbackLength: Int = 1,
    val flow: RtfFlow,
    val field: RtfField? = null,
    val infoField: String? = null,
)

private class RtfField(var instruction: String = "")

private class RtfPicture(var extension: String? = null, val data: ByteArrayOutputStream = ByteArrayOutputStream(), var halfByte: Int = -1)

private class RtfReader(private val bytes: ByteArray) {

    private val body = Element("body")
    private val notes = DraftNotes("rtf-note")
    private val images = linkedMapOf<String, ByteArray>()
    private val info = mutableMapOf<String, String>()
    private val mainFlow = RtfFlow(::appendParagraph)
    private var documentTitle: String? = null

    private var state = RtfState(flow = mainFlow)
    private val stack = ArrayDeque<RtfState>()
    private var position = 0
    private var ignorable = false
    private var toSkip = 0

    private var ansi: Charset = charset("windows-1252")
    private val fontCharsets = mutableMapOf<Int, Charset>()
    private var defaultFont = 0
    /** Octets d'un même encodage en attente : un caractère asiatique en prend deux. */
    private val pending = ByteArrayOutputStream()

    private val headingStyles = mutableMapOf<Int, Int>()
    private val titleStyles = mutableSetOf<Int>()
    private var currentStyle = 0
    private var styleName = StringBuilder()

    private val listLevels = mutableMapOf<Int, List<Int>>()
    private val listOfOverride = mutableMapOf<Int, Int>()
    private var levels = mutableListOf<Int>()
    private var listId = 0

    private val captured = StringBuilder()
    private var label: String? = null
    private var picture: RtfPicture? = null

    fun read(): DocumentDraft {
        while (position < bytes.size) {
            when (val char = (bytes[position++].toInt() and 0xFF).toChar()) {
                '{' -> { flushBytes(); toSkip = 0; ignorable = false; stack.addLast(state) }
                '}' -> { flushBytes(); toSkip = 0; ignorable = false; closeGroup() }
                '\\' -> readControl()
                '\r', '\n' -> Unit
                else -> when {
                    toSkip > 0 -> toSkip--
                    char.code < 0x80 && state.destination == Destination.BODY && pending.size() == 0 -> write(plainRun())
                    else -> literal(char)
                }
            }
        }
        flushBytes()
        mainFlow.finish(state.paragraph)
        return DocumentDraft(
            body = body,
            notes = notes.toElement(),
            title = info["title"] ?: documentTitle,
            authors = info["author"]?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            description = info["doccomm"],
            subjects = listOfNotNull(info["subject"]),
            images = images,
        )
    }

    /** Texte ASCII jusqu'à la prochaine commande, d'un seul tenant : un nœud par caractère épuiserait la mémoire sur un roman. */
    private fun plainRun(): String {
        val start = position - 1
        while (position < bytes.size && bytes[position] > 0 && bytes[position].toInt().toChar() !in RUN_ENDS) position++
        return String(bytes, start, position - start, Charsets.ISO_8859_1)
    }

    private fun literal(char: Char) {
        val picture = picture
        if (state.destination == Destination.PICTURE && picture != null) {
            val digit = Character.digit(char, 16)
            if (digit < 0) return
            if (picture.halfByte < 0) picture.halfByte = digit else {
                picture.data.write(picture.halfByte * 16 + digit)
                picture.halfByte = -1
            }
            return
        }
        if (char.code >= 0x80 || (pending.size() > 0 && currentCharset().newEncoder().maxBytesPerChar() > 1f)) {
            pending.write(char.code)
        } else {
            emit(char.toString())
        }
    }

    private fun currentCharset(): Charset = fontCharsets[state.font ?: defaultFont] ?: ansi

    private fun flushBytes() {
        if (pending.size() == 0) return
        val text = String(pending.toByteArray(), currentCharset())
        pending.reset()
        write(text)
    }

    private fun emit(text: String) {
        flushBytes()
        write(text)
    }

    private fun write(text: String) {
        when (state.destination) {
            Destination.BODY -> if (!state.hidden) state.flow.append(text, state.text)
            Destination.INSTRUCTION -> state.field?.let { it.instruction += text }
            Destination.STYLES -> styleName.append(text)
            Destination.INFO_FIELD, Destination.LABEL, Destination.BOOKMARK -> captured.append(text)
            else -> Unit
        }
    }

    private fun readControl() {
        if (position >= bytes.size) return
        val char = (bytes[position].toInt() and 0xFF).toChar()
        if (!char.isAsciiLetter()) {
            position++
            when (char) {
                '\'' -> {
                    val code = if (position + 2 <= bytes.size) String(bytes, position, 2, Charsets.ISO_8859_1).toIntOrNull(16) else null
                    position = minOf(position + 2, bytes.size)
                    if (toSkip > 0) toSkip-- else if (code != null) pending.write(code)
                }
                '*' -> ignorable = true
                else -> if (toSkip > 0) toSkip-- else when (char) {
                    '\\', '{', '}' -> emit(char.toString())
                    '~' -> emit("\u00A0")
                    '_' -> emit("\u2011")
                    '\r', '\n' -> control("par", null)
                }
            }
            return
        }
        val start = position
        while (position < bytes.size && bytes[position].toInt().toChar().isAsciiLetter()) position++
        val word = String(bytes, start, position - start, Charsets.ISO_8859_1)
        val numberStart = position
        if (position < bytes.size && bytes[position] == '-'.code.toByte()) position++
        while (position < bytes.size && bytes[position] in DIGITS) position++
        val number = String(bytes, numberStart, position - numberStart, Charsets.ISO_8859_1).toIntOrNull()
        if (number == null) position = numberStart
        if (position < bytes.size && bytes[position] == ' '.code.toByte()) position++

        if (word == "bin") {
            val end = (position.toLong() + (number ?: 0).coerceAtLeast(0)).coerceAtMost(bytes.size.toLong()).toInt()
            picture?.takeIf { state.destination == Destination.PICTURE }?.data?.write(bytes, position, end - position)
            position = end
            return
        }
        if (toSkip > 0) {
            toSkip--
            return
        }
        if (word == "u" && number != null) {
            emit(number.toChar().toString())
            toSkip = state.fallbackLength
            return
        }
        flushBytes()
        val starred = ignorable
        ignorable = false
        if (openDestination(word)) return
        // Destination annoncée comme facultative et inconnue d'ici : son texte n'est pas celui du livre.
        if (starred) state = state.copy(destination = Destination.SKIP) else control(word, number)
    }

    /** Le mot ouvre un groupe à part ; rend `false` pour une simple commande. */
    private fun openDestination(word: String): Boolean {
        if (state.destination == Destination.SKIP) return true
        when (word) {
            "fonttbl" -> state = state.copy(destination = Destination.FONTS)
            "stylesheet" -> state = state.copy(destination = Destination.STYLES)
            "listtable", "listoverridetable" -> state = state.copy(destination = Destination.LISTS)
            "info" -> state = state.copy(destination = Destination.INFO)
            "title", "author", "subject", "doccomm" -> {
                if (state.destination != Destination.INFO) return false
                captured.clear()
                state = state.copy(destination = Destination.INFO_FIELD, infoField = word)
            }
            // Seconde écriture d'une propriété, en Unicode : la première a perdu ses caractères hors de l'encodage.
            "ud" -> if (state.destination != Destination.INFO) state = state.copy(destination = Destination.SKIP)
            "listtext", "pntext" -> {
                captured.clear()
                state = state.copy(destination = Destination.LABEL)
            }
            "bkmkstart" -> {
                captured.clear()
                state = state.copy(destination = Destination.BOOKMARK)
            }
            "field" -> state = state.copy(field = RtfField())
            "fldinst" -> state = state.copy(destination = Destination.INSTRUCTION)
            "fldrslt" -> openFieldResult()
            "footnote" -> openNote()
            "shppict" -> Unit
            "shpinst" -> state = state.copy(destination = Destination.SHAPE)
            "shptxt" -> state = state.copy(destination = Destination.BODY)
            "pict" -> {
                picture = RtfPicture()
                state = state.copy(destination = Destination.PICTURE)
            }
            in SKIPPED_DESTINATIONS -> state = state.copy(destination = Destination.SKIP)
            else -> return false
        }
        return true
    }

    private fun openFieldResult() {
        val instruction = state.field?.instruction?.trim().orEmpty()
        // Le sommaire du document ferait double emploi avec celui du livre.
        if (instruction.startsWith("TOC ")) {
            state = state.copy(destination = Destination.SKIP)
            return
        }
        val link = HYPERLINK.find(instruction)?.let { match -> (if (match.groupValues[1].isEmpty()) "" else "#") + match.groupValues[2] }
        state = state.copy(destination = Destination.BODY, text = if (link != null) state.text.copy(link = link) else state.text)
    }

    private fun openNote() {
        val note = notes.cite(state.flow.paragraph())
        state.flow.breakRun()
        val flow = RtfFlow { source, _, _ ->
            if (!source.hasText()) return@RtfFlow
            if (note.childNodeSize() > 1) note.appendElement("br")
            source.childNodes().toList().forEach { note.appendChild(it) }
        }
        state = state.copy(destination = Destination.BODY, text = TextFormat(), paragraph = ParagraphFormat(), flow = flow)
    }

    private fun closeGroup() {
        val closed = state
        state = stack.removeLastOrNull() ?: return
        if (closed.flow !== state.flow) closed.flow.finish(closed.paragraph)
        if (closed.destination == state.destination) return
        when (closed.destination) {
            Destination.INFO_FIELD -> captured.toString().trim().takeIf { it.isNotEmpty() }?.let { info[closed.infoField!!] = it }
            Destination.LABEL -> label = captured.toString().trim()
            Destination.BOOKMARK -> captured.toString().trim().takeIf { it.isNotEmpty() }?.let {
                state.flow.paragraph().appendElement("span").id(it)
                state.flow.breakRun()
            }
            Destination.PICTURE -> closePicture()
            else -> Unit
        }
    }

    private fun closePicture() {
        val closed = picture ?: return
        picture = null
        val extension = closed.extension ?: return
        if (closed.data.size() == 0) return
        val name = "image-${images.size + 1}.$extension"
        images[name] = closed.data.toByteArray()
        state.flow.paragraph().appendElement("img").attr("src", "images/$name").attr("alt", "")
        state.flow.breakRun()
    }

    private fun control(word: String, number: Int?) {
        val on = number != 0
        val text = state.text
        val paragraph = state.paragraph
        when (state.destination) {
            Destination.FONTS -> when (word) {
                "f" -> state = state.copy(font = number)
                "fcharset" -> CODE_PAGES[number]?.let(::charsetOrNull)?.let { fontCharsets[state.font ?: 0] = it }
            }
            Destination.STYLES -> controlInStyles(word, number)
            Destination.LISTS -> controlInLists(word, number)
            Destination.PICTURE -> when (word) {
                "pngblip" -> picture?.extension = "png"
                "jpegblip" -> picture?.extension = "jpg"
            }
            else -> Unit
        }
        SPECIAL_CHARACTERS[word]?.let { emit(it); return }
        when (word) {
            "ansicpg" -> number?.let { charsetOrNull("windows-$it") ?: charsetOrNull("IBM$it") ?: charsetOrNull("x-windows-$it") }?.let { ansi = it }
            "mac" -> charsetOrNull("x-MacRoman")?.let { ansi = it }
            "pc" -> charsetOrNull("IBM437")?.let { ansi = it }
            "pca" -> charsetOrNull("IBM850")?.let { ansi = it }
            "deff" -> defaultFont = number ?: 0
            "uc" -> state = state.copy(fallbackLength = (number ?: 1).coerceAtLeast(0))
            "f" -> state = state.copy(font = number)
            "plain" -> state = state.copy(text = TextFormat(link = text.link), hidden = false, font = null)
            "b" -> state = state.copy(text = text.copy(bold = on))
            "i" -> state = state.copy(text = text.copy(italic = on))
            "strike", "striked" -> state = state.copy(text = text.copy(strike = on))
            "ul", "uld", "uldb", "ulw" -> state = state.copy(text = text.copy(underline = on))
            "ulnone" -> state = state.copy(text = text.copy(underline = false))
            "super" -> state = state.copy(text = text.copy(raised = if (on) true else null))
            "sub" -> state = state.copy(text = text.copy(raised = if (on) false else null))
            "nosupersub" -> state = state.copy(text = text.copy(raised = null))
            "v", "deleted" -> state = state.copy(hidden = on)
            "pard" -> state = state.copy(paragraph = ParagraphFormat())
            "s" -> state = state.copy(paragraph = paragraph.copy(style = number ?: 0))
            "outlinelevel" -> state = state.copy(paragraph = paragraph.copy(outline = number))
            "qc" -> state = state.copy(paragraph = paragraph.copy(alignment = "center"))
            "qr" -> state = state.copy(paragraph = paragraph.copy(alignment = "right"))
            "ql", "qj" -> state = state.copy(paragraph = paragraph.copy(alignment = null))
            "ls" -> state = state.copy(paragraph = paragraph.copy(list = number ?: 0))
            "ilvl" -> state = state.copy(paragraph = paragraph.copy(listLevel = (number ?: 0).coerceIn(0, 8)))
            "intbl" -> state = state.copy(paragraph = paragraph.copy(inTable = true))
        }
        if (state.destination != Destination.BODY) return
        when (word) {
            "par", "sect", "nestcell" -> state.flow.endParagraph(state.paragraph)
            "page" -> if (!state.paragraph.inTable) state.flow.endParagraph(state.paragraph)
            "line" -> state.flow.lineBreak()
            "trowd" -> state.flow.startRowDefinition()
            "clmgf", "clvmgf", "clvmrg" -> Unit
            "clmrg" -> state.flow.mergeNextCell()
            "cellx" -> state.flow.defineCell()
            "cell" -> state.flow.endCell(state.paragraph)
            "row" -> state.flow.endRow()
        }
    }

    private fun controlInStyles(word: String, number: Int?) {
        when (word) {
            "s", "cs", "ds", "ts" -> {
                closeStyle()
                currentStyle = if (word == "s") number ?: 0 else NO_STYLE
            }
            "outlinelevel" -> if (number in 0..5 && currentStyle != NO_STYLE) headingStyles[currentStyle] = number!! + 1
        }
    }

    /** Le nom d'un style suit ses propriétés, jusqu'au style suivant. */
    private fun closeStyle() {
        val name = styleName.toString().substringBefore(';').trim()
        styleName = StringBuilder()
        if (currentStyle == NO_STYLE) return
        HEADING_STYLE.find(name)?.let { headingStyles.putIfAbsent(currentStyle, it.groupValues[1].toInt()) }
        if (name.equals("title", ignoreCase = true)) titleStyles += currentStyle
    }

    private fun controlInLists(word: String, number: Int?) {
        when (word) {
            "list" -> levels = mutableListOf()
            "levelnfc" -> levels += number ?: 0
            "listid" -> {
                listId = number ?: 0
                if (levels.isNotEmpty()) listLevels.putIfAbsent(listId, levels)
            }
            "listoverride" -> levels = mutableListOf()
            "ls" -> number?.let { listOfOverride[it] = listId }
        }
    }

    private fun appendParagraph(source: Element, format: ParagraphFormat, flow: RtfFlow) {
        val marker = label
        label = null
        val out = flow.container(body)
        if (!source.hasText() && source.selectFirst("img") == null) return
        closeStyle()
        val isTitle = format.style in titleStyles
        val level = format.outline?.takeIf { it in 0..5 }?.plus(1) ?: headingStyles[format.style].takeIf { format.outline == null }
        if (isTitle || level != null) {
            flow.lists.close()
            source.tagName(if (isTitle) "h1" else "h$level")
            // La graisse d'un titre vient de son niveau.
            source.select("strong").forEach { it.unwrap() }
            if (isTitle && documentTitle == null) documentTitle = source.text()
            out.appendChild(source)
            return
        }
        val typedBullet = source.wholeText().trimStart().firstOrNull() in TYPED_BULLETS
        val tag = when {
            format.list > 0 -> if ((listLevels[listOfOverride[format.list]]?.getOrNull(format.listLevel) ?: BULLET) in setOf(BULLET, NO_NUMBER)) "ul" else "ol"
            !marker.isNullOrEmpty() -> if (marker.any(Char::isLetterOrDigit)) "ol" else "ul"
            typedBullet -> "ul"
            else -> null
        }
        if (tag != null) {
            if (typedBullet && marker == null) source.dropLeadingBullet()
            val item = flow.lists.appendItem(format.listLevel, tag, out)
            source.childNodes().toList().forEach { item.appendChild(it) }
            return
        }
        flow.lists.close()
        format.alignment?.let { source.attr("style", "text-align: $it") }
        out.appendChild(source)
    }

    /** Puce tapée comme un caractère, que la liste dessine déjà. */
    private fun Element.dropLeadingBullet() {
        val first = nodeStream(TextNode::class.java).filter { it.text().isNotBlank() }.findFirst().orElse(null) ?: return
        first.text(first.wholeText.trimStart().dropWhile { it in TYPED_BULLETS }.trimStart())
    }
}

/** Fil de texte : le corps du document, ou une note. Range ses paragraphes et ses cellules au fil des commandes. */
private class RtfFlow(private val onParagraph: (Element, ParagraphFormat, RtfFlow) -> Unit) {

    val lists = OpenLists()
    private var paragraph: Element? = null
    private var run: Pair<TextFormat, Element>? = null

    private var table: Element? = null
    private var row: Element? = null
    private var cell: Element? = null
    /** Cellules de la rangée : `true` pour celle que la précédente absorbe. */
    private val merged = mutableListOf<Boolean>()
    private var mergesNext = false

    fun paragraph(): Element = paragraph ?: Element("p").also { paragraph = it }

    fun breakRun() {
        run = null
    }

    fun append(text: String, format: TextFormat) {
        val target = run?.takeIf { it.first == format }?.second ?: format.openIn(paragraph()).also { run = format to it }
        target.appendText(text)
    }

    fun lineBreak() {
        paragraph().appendElement("br")
        breakRun()
    }

    fun endParagraph(format: ParagraphFormat) {
        val ended = paragraph ?: return
        paragraph = null
        breakRun()
        if (format.inTable) {
            if (cell == null) {
                lists.close()
                cell = Element("td")
            }
        } else {
            table = null
            row = null
            cell = null
        }
        onParagraph(ended, format, this)
    }

    /** Où va le paragraphe qui s'achève : la cellule ouverte, sinon [body]. */
    fun container(body: Element): Element {
        if (cell != null && table == null) table = body.appendElement("table")
        return cell ?: body
    }

    fun startRowDefinition() {
        merged.clear()
        mergesNext = false
    }

    fun mergeNextCell() {
        mergesNext = true
    }

    fun defineCell() {
        merged += mergesNext
        mergesNext = false
    }

    fun endCell(format: ParagraphFormat) {
        paragraph()
        endParagraph(format.copy(inTable = true))
        val target = row ?: Element("tr").also { row = it }
        target.appendChild(cell!!.apply { unwrapSingleParagraph() })
        cell = null
        lists.close()
    }

    fun endRow() {
        val ended = row ?: return
        row = null
        ended.children().toList().forEachIndexed { index, cell ->
            if (merged.getOrNull(index) != true || index == 0) return@forEachIndexed
            val holder = cell.previousElementSibling() ?: return@forEachIndexed
            holder.attr("colspan", "${(holder.attr("colspan").toIntOrNull() ?: 1) + 1}")
            cell.remove()
        }
        if (ended.hasText() || ended.selectFirst("img") != null) table?.appendChild(ended)
    }

    fun finish(format: ParagraphFormat) {
        endParagraph(format)
        endRow()
    }
}

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

private fun charsetOrNull(name: String): Charset? = runCatching { charset(name) }.getOrNull()

private val DIGITS = '0'.code.toByte()..'9'.code.toByte()
private const val RUN_ENDS = "{}\\\r\n"
private const val NO_STYLE = -1
private const val BULLET = 23
private const val NO_NUMBER = 255
private val TYPED_BULLETS = setOf('\u2022', '\u25CF', '\u25AA')
private val HEADING_STYLE = Regex("^heading ([1-6])$", RegexOption.IGNORE_CASE)
private val HYPERLINK = Regex("^HYPERLINK\\s+(\\\\l\\s+)?\"([^\"]+)\"", RegexOption.IGNORE_CASE)

/** Encodage de chaque jeu de caractères de police (`\fcharset`). */
private val CODE_PAGES = mapOf(
    77 to "x-MacRoman", 128 to "windows-31j", 129 to "x-windows-949", 134 to "GBK", 136 to "Big5", 161 to "windows-1253",
    162 to "windows-1254", 163 to "windows-1258", 177 to "windows-1255", 178 to "windows-1256", 186 to "windows-1257",
    204 to "windows-1251", 222 to "x-windows-874", 238 to "windows-1250",
)

private val SPECIAL_CHARACTERS = mapOf(
    "tab" to " ", "emdash" to "\u2014", "endash" to "\u2013", "lquote" to "\u2018", "rquote" to "\u2019",
    "ldblquote" to "\u201C", "rdblquote" to "\u201D", "bullet" to "\u2022", "emspace" to "\u2003", "enspace" to "\u2002", "qmspace" to "\u2005",
)

private val SKIPPED_DESTINATIONS = setOf(
    "colortbl", "header", "headerl", "headerr", "headerf", "footer", "footerl", "footerr", "footerf", "nonshppict", "shprslt", "objdata",
    "xe", "tc", "tcn", "annotation", "bkmkend", "pn", "nesttableprops", "nonesttables", "filetbl", "revtbl", "generator",
    "creatim", "revtim", "printim", "buptim", "operator", "company", "manager", "category", "keywords", "comment", "hlinkbase",
)

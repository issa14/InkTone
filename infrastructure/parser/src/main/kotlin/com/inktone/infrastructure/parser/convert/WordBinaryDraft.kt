package com.inktone.infrastructure.parser.convert

import org.jsoup.nodes.Element

/** Document Word 97 à 2003 : titres, styles, listes, tableaux, liens, images PNG et JPEG, notes. */
internal fun wordBinaryDraft(bytes: ByteArray): DocumentDraft = WordBinaryConverter(WordBinaryFile(bytes)).read()

private class WordBinaryConverter(private val file: WordBinaryFile) {

    /** Champ ouvert (lien, sommaire, numéro de page…) : sa commande, puis le résultat affiché. */
    private class Field(val instruction: StringBuilder = StringBuilder(), var showsResult: Boolean = false, var link: String? = null)

    private val body = Element("body")
    private val notes = DraftNotes("doc-note")
    private val images = linkedMapOf<String, ByteArray>()
    private val fields = ArrayDeque<Field>()
    private val lists = OpenLists()
    private var documentTitle: String? = null

    private var table: Element? = null
    private var row: Element? = null
    private var cell: Element? = null

    fun read(): DocumentDraft {
        var paragraph = InlineText(Element("p"))
        for (position in 0 until file.bodyLength) {
            when (val char = file.text[position]) {
                PARAGRAPH_END, CELL_END, PAGE_BREAK -> {
                    paragraph.flush()
                    endParagraph(paragraph.out, position, char)
                    paragraph = InlineText(Element("p"))
                }
                else -> append(char, position, paragraph)
            }
        }
        paragraph.flush()
        if (paragraph.out.hasContent()) body.appendChild(paragraph.out)
        val summary = file.summary
        return DocumentDraft(
            body = body,
            notes = notes.toElement(),
            title = summary[TITLE] ?: documentTitle,
            authors = summary[AUTHOR]?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            description = summary[COMMENTS],
            subjects = listOfNotNull(summary[SUBJECT]),
            images = images,
        )
    }

    private fun endParagraph(source: Element, position: Int, mark: Char) {
        val (style, properties) = file.paragraphProperties(position)
        fun value(code: Int) = properties.lastOrNull { it.code == code }
        val isInTable = value(IN_TABLE)?.isOn == true
        if (mark == CELL_END && isInTable) {
            if (value(ROW_END)?.isOn == true) endRow() else endCell(source, style, properties)
            return
        }
        if (!isInTable) {
            endRow()
            table = null
        }
        val out = if (isInTable) cell ?: Element("td").also { cell = it; lists.close() } else body
        appendParagraph(source, style, properties, out)
    }

    private fun appendParagraph(source: Element, style: Int, properties: List<WordProperty>, out: Element) {
        if (!source.hasContent()) return
        fun value(code: Int) = properties.lastOrNull { it.code == code }
        val isTitle = file.isTitle(style)
        val level = value(OUTLINE_LEVEL)?.byte?.let { if (it in 0..5) it + 1 else null } ?: file.headingLevel(style)
        if ((isTitle || level != null) && source.hasText()) {
            lists.close()
            source.tagName(if (isTitle) "h1" else "h$level")
            // La graisse d'un titre vient de son niveau.
            source.select("strong").forEach { it.unwrap() }
            if (isTitle && documentTitle == null) documentTitle = source.text()
            out.appendChild(source)
            return
        }
        val list = value(LIST)?.short ?: 0
        if (list in 1..MAX_LIST) {
            val listLevel = (value(LIST_LEVEL)?.byte ?: 0).coerceIn(0, 8)
            val item = lists.appendItem(listLevel, if (file.isNumbered(list, listLevel)) "ol" else "ul", out)
            source.childNodes().toList().forEach { item.appendChild(it) }
            return
        }
        lists.close()
        when ((value(ALIGNMENT) ?: value(OLD_ALIGNMENT))?.byte) {
            1 -> source.attr("style", "text-align: center")
            2 -> source.attr("style", "text-align: right")
        }
        out.appendChild(source)
    }

    private fun endCell(source: Element, style: Int, properties: List<WordProperty>) {
        val ended = cell ?: Element("td").also { lists.close() }
        cell = null
        appendParagraph(source, style, properties, ended)
        lists.close()
        ended.unwrapSingleParagraph()
        (row ?: Element("tr").also { row = it }).appendChild(ended)
    }

    private fun endRow() {
        val ended = row ?: return
        row = null
        cell = null
        if (ended.hasContent()) (table ?: body.appendElement("table").also { table = it }).appendChild(ended)
    }

    /** Ajoute le caractère [char] au paragraphe [target], ou ce qu'il représente : note, image, champ. */
    private fun append(char: Char, position: Int, target: InlineText) {
        when (char) {
            FIELD_START -> fields.addLast(Field())
            FIELD_SEPARATOR -> fields.lastOrNull()?.let { field ->
                val instruction = field.instruction.toString().trim()
                // Le sommaire du document ferait double emploi avec celui du livre.
                field.showsResult = !instruction.startsWith("TOC ")
                field.link = HYPERLINK.find(instruction)?.let { (if (it.groupValues[1].isEmpty()) "" else "#") + it.groupValues[2] }
            }
            FIELD_END -> fields.removeLastOrNull()
            else -> when {
                fields.lastOrNull()?.showsResult == false -> fields.last().instruction.append(char)
                fields.any { !it.showsResult } -> Unit
                else -> appendVisible(char, position, target)
            }
        }
    }

    private fun appendVisible(char: Char, position: Int, target: InlineText) {
        file.bookmarks[position]?.forEach { name -> target.block().appendElement("span").id(name) }
        val properties = file.textProperties(position)
        // Masqué, ou supprimé en suivi des modifications.
        if (properties.any { (it.code == HIDDEN || it.code == DELETED) && it.isOn }) return
        when (char) {
            PICTURE -> {
                val picture = properties.lastOrNull { it.code == PICTURE_LOCATION }?.let { file.picture(it.int) } ?: return
                val name = "image-${images.size + 1}.${picture.first}"
                images[name] = picture.second
                target.block().appendElement("img").attr("src", "images/$name").attr("alt", "")
            }
            NOTE_REFERENCE -> file.notes[position]?.let { range ->
                val note = InlineText(notes.cite(target.block()))
                appendNote(range, note)
            }
            LINE_BREAK -> target.block().appendElement("br")
            '\t' -> target.append(' ', properties, ::formatOf)
            NO_BREAK_HYPHEN -> target.append('\u2011', properties, ::formatOf)
            else -> if (char >= ' ') target.append(char, properties, ::formatOf)
        }
    }

    private fun appendNote(range: IntRange, note: InlineText) {
        // Un appel de note au milieu d'un lien : la note a ses propres champs.
        val outer = fields.toList()
        fields.clear()
        var hasLine = false
        for (position in range) {
            when (val char = file.text[position]) {
                PARAGRAPH_END -> hasLine = true
                // Le numéro de la note, déjà écrit.
                NOTE_REFERENCE -> Unit
                else -> {
                    if (hasLine) note.block().appendElement("br")
                    hasLine = false
                    append(char, position, note)
                }
            }
        }
        note.flush()
        fields.clear()
        fields.addAll(outer)
    }

    private fun formatOf(properties: List<WordProperty>): TextFormat {
        val link = fields.lastOrNull { it.link != null }?.link
        return properties.fold(TextFormat(link = link)) { format, property ->
            when (property.code) {
                BOLD -> format.copy(bold = property.isOn)
                ITALIC -> format.copy(italic = property.isOn)
                STRIKE -> format.copy(strike = property.isOn)
                UNDERLINE -> format.copy(underline = property.byte != 0)
                RAISED -> format.copy(raised = when (property.byte) { 1 -> true; 2 -> false; else -> null })
                else -> format
            }
        }
    }

    /** Texte d'un paragraphe, gardé d'un seul tenant tant que sa mise en forme ne change pas. */
    private inner class InlineText(val out: Element) {
        private val pending = StringBuilder()
        private var format = TextFormat()
        private var properties: List<WordProperty>? = null
        private var openLink: String? = null

        fun append(char: Char, source: List<WordProperty>, read: (List<WordProperty>) -> TextFormat) {
            val link = fields.lastOrNull { it.link != null }?.link
            if (source !== properties || link != openLink) {
                properties = source
                openLink = link
                val next = read(source)
                if (next != format) flush()
                format = next
            }
            pending.append(char)
        }

        /** Le paragraphe, prêt à recevoir autre chose que du texte. */
        fun block(): Element {
            flush()
            return out
        }

        fun flush() {
            if (pending.isEmpty()) return
            format.openIn(out).appendText(pending.toString())
            pending.clear()
        }
    }

    private fun Element.hasContent(): Boolean = hasText() || selectFirst("img") != null

    private companion object {
        const val PICTURE = '\u0001'
        const val NOTE_REFERENCE = '\u0002'
        const val CELL_END = '\u0007'
        const val LINE_BREAK = '\u000B'
        const val PAGE_BREAK = '\u000C'
        const val PARAGRAPH_END = '\r'
        const val FIELD_START = '\u0013'
        const val FIELD_SEPARATOR = '\u0014'
        const val FIELD_END = '\u0015'
        const val NO_BREAK_HYPHEN = '\u001E'

        // Propriétés de texte puis de paragraphe, par leur code dans [MS-DOC].
        const val DELETED = 0x0800
        const val BOLD = 0x0835
        const val ITALIC = 0x0836
        const val STRIKE = 0x0837
        const val HIDDEN = 0x083C
        const val UNDERLINE = 0x2A3E
        const val RAISED = 0x2A48
        const val PICTURE_LOCATION = 0x6A03
        const val ALIGNMENT = 0x2461
        const val OLD_ALIGNMENT = 0x2403
        const val IN_TABLE = 0x2416
        const val ROW_END = 0x2417
        const val OUTLINE_LEVEL = 0x2640
        const val LIST_LEVEL = 0x260A
        const val LIST = 0x460B
        const val MAX_LIST = 0x7FE

        const val TITLE = 2
        const val SUBJECT = 3
        const val AUTHOR = 4
        const val COMMENTS = 6
        val HYPERLINK = Regex("^HYPERLINK\\s+(\\\\l\\s+)?\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    }
}

package com.inktone.infrastructure.parser.convert

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** Conteneur OLE des anciens fichiers Office : un petit système de fichiers, à blocs chaînés par une table. */
internal class OleFile(private val bytes: ByteArray) {

    private class Entry(val start: Int, val size: Int)

    private val sectorSize: Int
    private val nextSector: IntArray
    private val nextMiniSector: IntArray
    private val miniCutoff: Int
    private val entries: Map<String, Entry>
    private val miniStream: ByteArray

    init {
        require(isOle(bytes)) { "Pas un fichier Office ancien" }
        sectorSize = 1 shl bytes.le16(30).also { require(it in 7..16) { "Taille de bloc inconnue" } }
        nextSector = tableOf(fatSectors())
        miniCutoff = bytes.le32(56)
        nextMiniSector = tableOf(chain(bytes.le32(60), nextSector))
        val directory = read(bytes.le32(48))
        var root = Entry(END, 0)
        entries = buildMap {
            for (start in 0..directory.size - ENTRY_SIZE step ENTRY_SIZE) {
                val nameLength = directory.le16(start + 64)
                if (nameLength !in 2..64) continue
                val entry = Entry(directory.le32(start + 116), directory.le32(start + 120))
                if (directory.u8(start + 66) == ROOT) root = entry
                putIfAbsent(String(directory, start, nameLength - 2, Charsets.UTF_16LE), entry)
            }
        }
        miniStream = if (root.start >= 0) read(root.start) else ByteArray(0)
    }

    fun stream(name: String): ByteArray? {
        val entry = entries[name] ?: return null
        val content = if (entry.size >= miniCutoff) read(entry.start) else {
            ByteArrayOutputStream().also { out ->
                chain(entry.start, nextMiniSector).forEach { sector -> out.writeSlice(miniStream, sector.toLong() * MINI_SECTOR, MINI_SECTOR) }
            }.toByteArray()
        }
        return content.copyOf(entry.size.coerceIn(0, content.size))
    }

    /** Blocs de la table elle-même : les 109 premiers sont dans l'en-tête, les suivants dans une chaîne à part. */
    private fun fatSectors(): List<Int> {
        val sectors = (0 until HEADER_FAT_SECTORS).mapTo(mutableListOf()) { bytes.le32(76 + 4 * it) }
        var extra = bytes.le32(68)
        var visited = 0
        while (extra >= 0 && visited++ < bytes.size / sectorSize) {
            val start = offsetOf(extra).toInt()
            val perSector = sectorSize / 4 - 1
            repeat(perSector) { sectors += bytes.le32(start + 4 * it) }
            extra = bytes.le32(start + 4 * perSector)
        }
        return sectors.filter { it >= 0 }
    }

    private fun tableOf(sectors: List<Int>): IntArray {
        val content = ByteArrayOutputStream().also { out -> sectors.forEach { out.writeSlice(bytes, offsetOf(it), sectorSize) } }.toByteArray()
        return IntArray(content.size / 4) { content.le32(4 * it) }
    }

    private fun read(start: Int): ByteArray =
        ByteArrayOutputStream().also { out -> chain(start, nextSector).forEach { out.writeSlice(bytes, offsetOf(it), sectorSize) } }.toByteArray()

    /** Une chaîne abîmée peut boucler : elle n'a jamais plus de maillons que la table. */
    private fun chain(start: Int, table: IntArray): List<Int> =
        generateSequence(start) { table.getOrNull(it) }.takeWhile { it in table.indices }.take(table.size).toList()

    private fun offsetOf(sector: Int): Long = (sector + 1L) * sectorSize

    private fun ByteArrayOutputStream.writeSlice(source: ByteArray, start: Long, length: Int) {
        if (start < source.size) write(source, start.toInt(), minOf(length, source.size - start.toInt()))
    }

    companion object {
        private const val END = -2
        private const val ROOT = 5
        private const val ENTRY_SIZE = 128
        private const val MINI_SECTOR = 64
        private const val HEADER_FAT_SECTORS = 109
        private val MAGIC = intArrayOf(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)

        fun isOle(bytes: ByteArray): Boolean = bytes.size > 512 && MAGIC.indices.all { bytes.u8(it) == MAGIC[it] }
    }
}

/** Une propriété de texte ou de paragraphe : son code, et l'endroit de sa valeur. */
internal class WordProperty(val code: Int, private val data: ByteArray, private val at: Int) {
    val byte: Int get() = data.u8(at)
    val short: Int get() = data.le16(at)
    val int: Int get() = data.le32(at)

    /** Vrai aussi pour « comme le style, inversé » : le style des passages courants n'est ni gras ni italique. */
    val isOn: Boolean get() = byte == 1 || byte == 0x81
}

/**
 * Document Word 97 à 2003 (`.doc`), d'après la spécification publiée [MS-DOC] : le texte est
 * morcelé, et sa mise en forme rangée à part, par adresse de caractère dans le fichier.
 * Word 6 et 95 rangent tout autrement : seul leur texte est lu.
 */
internal class WordBinaryFile(bytes: ByteArray) {

    private val ole = OleFile(bytes)
    private val main = requireNotNull(ole.stream("WordDocument")) { "Pas un document Word" }
    private val isOldLayout = main.le16(2) < WORD_97
    private val table: ByteArray
    private val data: ByteArray by lazy { ole.stream("Data") ?: ByteArray(0) }

    /** Corps, puis notes de bas de page, en-têtes, macros, commentaires et notes de fin, bout à bout. */
    val text: CharArray
    private val addresses: IntArray

    val bodyLength: Int
    val footnotesStart: Int
    val endnotesStart: Int

    init {
        val flags = main.le16(10)
        if (flags and ENCRYPTED != 0) throw ProtectedDocumentException()
        if (isOldLayout) {
            check(flags and COMPLEX == 0) { "Word 6 ou 95 à enregistrement rapide" }
            table = ByteArray(0)
            bodyLength = main.le32(52)
            val start = main.le32(24)
            text = String(main, start, bodyLength, WINDOWS_1252).toCharArray()
            addresses = IntArray(text.size) { start + it }
            footnotesStart = text.size
            endnotesStart = text.size
        } else {
            table = requireNotNull(ole.stream(if (flags and SECOND_TABLE != 0) "1Table" else "0Table")) { "Document sans table" }
            val lengths = List(6) { main.le32(0x4C + 4 * it) }
            val pieces = pieces()
            val total = pieces.sumOf { it.length }
            check(total in 0..main.size) { "Texte démesuré" }
            text = CharArray(total)
            addresses = IntArray(total)
            var position = 0
            for (piece in pieces) {
                val width = if (piece.isUnicode) 2 else 1
                String(main, piece.address, piece.length * width, if (piece.isUnicode) Charsets.UTF_16LE else WINDOWS_1252).toCharArray(text, position)
                repeat(piece.length) { addresses[position++] = piece.address + it * width }
            }
            bodyLength = lengths[0].coerceIn(0, total)
            footnotesStart = bodyLength
            endnotesStart = bodyLength + lengths[1] + lengths[2] + lengths[3] + lengths[4]
        }
    }

    private class Piece(val length: Int, val address: Int, val isUnicode: Boolean)

    private fun pieces(): List<Piece> {
        val clx = section(CLX)
        var at = 0
        while (at < clx.size && clx.u8(at) == 1) at += 3 + clx.le16(at + 1)
        check(clx.u8(at) == 2) { "Texte introuvable" }
        val plan = clx.copyOfRange(at + 5, at + 5 + clx.le32(at + 1))
        val count = (plan.size - 4) / 12
        return List(count) { index ->
            val length = plan.le32(4 * index + 4) - plan.le32(4 * index)
            check(length >= 0) { "Texte morcelé de travers" }
            val raw = plan.le32(4 * (count + 1) + 8 * index + 2)
            val isUnicode = raw and COMPRESSED == 0
            Piece(length, if (isUnicode) raw else (raw and COMPRESSED.inv()) / 2, isUnicode)
        }
    }

    /** Morceau de la table annoncé par la paire adresse-longueur de rang [index] de l'en-tête. */
    private fun section(index: Int): ByteArray {
        val at = SECTIONS + 8 * index
        if (isOldLayout || at + 8 > main.size) return ByteArray(0)
        val start = main.le32(at)
        val length = main.le32(at + 4)
        return if (length <= 0 || start < 0 || start.toLong() + length > table.size) ByteArray(0) else table.copyOfRange(start, start + length)
    }

    /** Positions d'une suite dont chaque élément porte [size] octets de plus. */
    private fun positions(index: Int, size: Int): List<Int> {
        val section = section(index)
        return if (section.size < 4) emptyList() else List((section.size - 4) / (4 + size) + 1) { section.le32(4 * it) }
    }

    // --- Mise en forme

    private class FormatRun(val start: Int, val end: Int, val style: Int, val properties: List<WordProperty>)

    private val textRuns: List<FormatRun> by lazy {
        formatRuns(TEXT_FORMATS) { page, at, runCount, run ->
            val start = 2 * page.u8(at + 4 * (runCount + 1) + run)
            if (start == 0) 0 to emptyList() else 0 to properties(page, at + start + 1, page.u8(at + start))
        }
    }
    private val paragraphRuns: List<FormatRun> by lazy {
        formatRuns(PARAGRAPH_FORMATS) { page, at, runCount, run ->
            var start = at + 2 * page.u8(at + 4 * (runCount + 1) + 13 * run)
            if (start == at) return@formatRuns 0 to emptyList()
            // Deux façons d'écrire la longueur, selon sa parité.
            val half = page.u8(start++)
            val length = if (half == 0) 2 * page.u8(start++) else 2 * half - 1
            page.le16(start) to properties(page, start + 2, length - 2)
        }
    }

    private fun formatRuns(index: Int, read: (ByteArray, Int, Int, Int) -> Pair<Int, List<WordProperty>>): List<FormatRun> {
        val section = section(index)
        val count = (section.size - 4) / 8
        return (0 until count).flatMap { number ->
            val page = (section.le32(4 * (count + 1) + 4 * number) and 0x3FFFFF) * PAGE
            if (page < 0 || page + PAGE > main.size) return@flatMap emptyList()
            val runCount = main.u8(page + PAGE - 1)
            List(runCount) { run ->
                val (style, properties) = runCatching { read(main, page, runCount, run) }.getOrDefault(0 to emptyList())
                FormatRun(main.le32(page + 4 * run), main.le32(page + 4 * run + 4), style, properties)
            }
        }.sortedBy { it.start }
    }

    private fun List<FormatRun>.at(position: Int): FormatRun? {
        val address = addresses[position]
        val index = binarySearch { if (it.end <= address) -1 else if (it.start > address) 1 else 0 }
        return getOrNull(index)
    }

    /** Propriétés du caractère [position]. Deux caractères d'un même passage rendent la même liste. */
    fun textProperties(position: Int): List<WordProperty> = textRuns.at(position)?.properties.orEmpty()

    /** Style et propriétés du paragraphe qui s'achève en [position]. */
    fun paragraphProperties(position: Int): Pair<Int, List<WordProperty>> =
        paragraphRuns.at(position)?.let { it.style to it.properties } ?: (0 to emptyList())

    private fun properties(source: ByteArray, start: Int, length: Int): List<WordProperty> = buildList {
        var at = start
        val end = minOf(start + length, source.size)
        while (at + 2 < end) {
            val code = source.le16(at)
            at += 2
            add(WordProperty(code, source, at))
            at += when (code ushr 13) {
                0, 1 -> 1
                2, 4, 5 -> 2
                3 -> 4
                7 -> 3
                else -> if (code == TABLE_DEFINITION) source.le16(at) + 1 else source.u8(at) + 1
            }
        }
    }

    // --- Styles et listes

    private class Style(val builtIn: Int, val base: Int)

    private val styles: List<Style?> by lazy {
        val sheet = section(STYLES)
        if (sheet.size < 4) return@lazy emptyList()
        var at = 2 + sheet.le16(0)
        List(sheet.le16(2)) {
            if (at + 2 > sheet.size) return@List null
            val length = sheet.le16(at)
            val style = if (length < 4) null else Style(sheet.le16(at + 2) and 0xFFF, sheet.le16(at + 4) ushr 4)
            at += 2 + length
            style
        }
    }

    /** Niveau de titre du style [style] ou de celui dont il dérive. */
    fun headingLevel(style: Int): Int? = generateSequence(styles.getOrNull(style)) { styles.getOrNull(it.base) }.take(10)
        .firstOrNull { it.builtIn in 1..9 }?.builtIn?.takeIf { it <= 6 }

    fun isTitle(style: Int): Boolean = styles.getOrNull(style)?.builtIn == TITLE_STYLE

    /** Format de numéro de chaque niveau, pour chaque liste que citent les paragraphes. */
    private val listFormats: List<List<Int>> by lazy {
        runCatching {
            val definitions = section(LISTS)
            // Les niveaux suivent la liste des listes, au-delà de la longueur annoncée.
            var at = main.le32(SECTIONS + 8 * LISTS) + definitions.size
            val levels = List(definitions.le16(0)) { index ->
                val start = 2 + 28 * index
                val isSimple = definitions.u8(start + 26) and 1 != 0
                definitions.le32(start) to List(if (isSimple) 1 else 9) {
                    val format = table.u8(at + 4)
                    at += 28 + table.u8(at + 24) + table.u8(at + 25)
                    at += 2 + 2 * table.le16(at)
                    format
                }
            }.toMap()
            val overrides = section(LIST_OVERRIDES)
            List(overrides.le32(0)) { levels[overrides.le32(4 + 16 * it)].orEmpty() }
        }.getOrDefault(emptyList())
    }

    fun isNumbered(list: Int, level: Int): Boolean =
        listFormats.getOrNull(list - 1)?.let { it.getOrNull(level) ?: it.lastOrNull() }.let { it != null && it != BULLET && it != NO_NUMBER }

    // --- Notes, signets, images, propriétés

    /** Pour chaque appel de note, sa position dans le corps et l'étendue de son texte. */
    val notes: Map<Int, IntRange> by lazy {
        fun notes(references: Int, texts: Int, start: Int): List<Pair<Int, IntRange>> {
            val ends = positions(texts, 0)
            return positions(references, 2).dropLast(1).mapIndexedNotNull { index, position ->
                val from = start + (ends.getOrNull(index) ?: return@mapIndexedNotNull null)
                val to = start + (ends.getOrNull(index + 1) ?: return@mapIndexedNotNull null)
                if (from in 0..to && to <= text.size) position to (from until to) else null
            }
        }
        (notes(FOOTNOTE_REFERENCES, FOOTNOTE_TEXTS, footnotesStart) + notes(ENDNOTE_REFERENCES, ENDNOTE_TEXTS, endnotesStart)).toMap()
    }

    val bookmarks: Map<Int, List<String>> by lazy {
        runCatching {
            val names = section(BOOKMARK_NAMES)
            if (names.size < 6) return@runCatching emptyMap()
            val starts = positions(BOOKMARK_STARTS, 4)
            var at = 6
            List(names.le16(2)) { index ->
                val length = 2 * names.le16(at)
                val name = String(names, at + 2, length, Charsets.UTF_16LE)
                at += 2 + length
                starts[index] to name
            }.groupBy({ it.first }, { it.second })
        }.getOrDefault(emptyMap())
    }

    /** Image rangée en [position] du flux de données, avec son extension ; `null` pour un dessin vectoriel. */
    fun picture(position: Int): Pair<String, ByteArray>? {
        if (position < 0 || position + 6 > data.size) return null
        val end = position + data.le32(position).coerceIn(0, data.size - position)
        for (at in position + data.le16(position + 4) until end - 8) {
            when {
                data.u8(at) == 0x89 && data.le32(at + 1) == PNG -> return "png" to data.copyOfRange(at, end)
                data.u8(at) == 0xFF && data.u8(at + 1) == 0xD8 && data.u8(at + 2) == 0xFF -> return "jpg" to data.copyOfRange(at, end)
            }
        }
        return null
    }

    /** Titre, sujet, auteur… par numéro de propriété. */
    val summary: Map<Int, String> by lazy {
        runCatching {
            val stream = ole.stream("\u0005SummaryInformation") ?: return@runCatching emptyMap()
            val start = stream.le32(44)
            val offsets = List(stream.le32(start + 4)) { stream.le32(start + 8 + 8 * it) to start + stream.le32(start + 12 + 8 * it) }
            val encoding = when (val page = offsets.firstOrNull { it.first == 1 }?.let { stream.le16(it.second + 4) }) {
                null -> WINDOWS_1252
                65001 -> Charsets.UTF_8
                else -> runCatching { charset("windows-$page") }.getOrDefault(WINDOWS_1252)
            }
            offsets.mapNotNull { (id, at) ->
                val length = stream.le32(at + 4)
                when (stream.le32(at)) {
                    30 -> id to String(stream, at + 8, length, encoding)
                    31 -> id to String(stream, at + 8, 2 * length, Charsets.UTF_16LE)
                    else -> null
                }
            }.associate { (id, value) -> id to value.trimEnd('\u0000').trim() }.filterValues { it.isNotEmpty() }
        }.getOrDefault(emptyMap())
    }

    private companion object {
        const val WORD_97 = 0xC1
        const val ENCRYPTED = 0x0100
        const val COMPLEX = 0x0004
        const val SECOND_TABLE = 0x0200
        const val COMPRESSED = 0x40000000
        const val PAGE = 512
        const val SECTIONS = 0x9A
        const val STYLES = 1
        const val FOOTNOTE_REFERENCES = 2
        const val FOOTNOTE_TEXTS = 3
        const val TEXT_FORMATS = 12
        const val PARAGRAPH_FORMATS = 13
        const val BOOKMARK_NAMES = 21
        const val BOOKMARK_STARTS = 22
        const val CLX = 33
        const val ENDNOTE_REFERENCES = 46
        const val ENDNOTE_TEXTS = 47
        const val LISTS = 73
        const val LIST_OVERRIDES = 74
        const val TABLE_DEFINITION = 0xD608
        const val TITLE_STYLE = 62
        const val BULLET = 23
        const val NO_NUMBER = 255
        const val PNG = 0x0D474E50
        val WINDOWS_1252: Charset = charset("windows-1252")
    }
}

private fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xFF
private fun ByteArray.le16(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)
private fun ByteArray.le32(offset: Int): Int = le16(offset) or (le16(offset + 2) shl 16)

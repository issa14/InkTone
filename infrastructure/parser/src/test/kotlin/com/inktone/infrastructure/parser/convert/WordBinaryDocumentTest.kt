package com.inktone.infrastructure.parser.convert

import com.inktone.domain.service.ConvertibleDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream

class WordBinaryDocumentTest {

    /** Paragraphe : son texte, marque de fin comprise, son style et ses propriétés. */
    private class Paragraph(val text: String, val style: Int = 0, vararg val properties: Int)

    @Test
    fun `un document Word 97 garde titres, styles, tableaux, liens et notes`() {
        val bold = intArrayOf(0x35, 0x08, 1)
        val deleted = intArrayOf(0x00, 0x08, 1)
        val inTable = intArrayOf(0x16, 0x24, 1)
        val rowEnd = inTable + intArrayOf(0x17, 0x24, 1)
        val bytes = document(
            body = listOf(
                Paragraph("Le Phare\r", style = 1),
                Paragraph("Un mot gras et un mot effacé.\u0002\r", properties = intArrayOf(0x03, 0x24, 1)),
                Paragraph("\u0013HYPERLINK \"https://example.org/\"\u0014Le site\u0015 du phare\r"),
                Paragraph("\u0013TOC \\o\u0014Le Phare 1\u0015\r"),
                Paragraph("A\u0007", properties = inTable),
                Paragraph("B\u0007", properties = inTable),
                Paragraph("\u0007", properties = rowEnd),
                Paragraph("Fin.\r"),
            ),
            formats = mapOf("gras" to bold, " effacé" to deleted),
            note = "\u0002 La note.\r",
        )

        val draft = readDraft(bytes.inputStream(), ConvertibleDocument.DOC)!!

        assertEquals("Le Phare", draft.body.select("h1").text())
        assertEquals("gras", draft.body.select("strong").text())
        assertEquals("Un mot gras et un mot.1", draft.body.select("p").first()!!.text())
        assertEquals("text-align: center", draft.body.select("p").first()!!.attr("style"))
        assertEquals("https://example.org/", draft.body.select("a:contains(Le site)").attr("href"))
        assertEquals(listOf("A", "B"), draft.body.select("table tr td").eachText())
        assertEquals("Fin.", draft.body.children().last()!!.text())
        assertEquals("1. La note.", draft.notes!!.text())
        assertEquals("le sommaire du document disparaît", 1, "Le Phare".toRegex().findAll(draft.body.text()).count())
    }

    @Test
    fun `sous l'extension doc, le contenu dit le vrai format`() {
        fun textOf(content: String) = readDraft(content.byteInputStream(), ConvertibleDocument.DOC)?.body?.text()

        assertEquals("Bonjour.", textOf("{\\rtf1\\ansi Bonjour.\\par}"))
        assertEquals("Bonjour.", textOf("<html><body><p>Bonjour.</p></body></html>"))
        assertThrows(IllegalArgumentException::class.java) { textOf("Bonjour.") }
    }

    @Test
    fun `un document chiffre est annonce protege, un document tronque est refuse`() {
        val bytes = document(listOf(Paragraph("Secret\r")), emptyMap(), note = null)
        val encrypted = bytes.clone().also { it[MAIN_OFFSET + 11] = (it[MAIN_OFFSET + 11].toInt() or 1).toByte() }

        assertThrows(ProtectedDocumentException::class.java) { readDraft(encrypted.inputStream(), ConvertibleDocument.DOC) }
        assertNull(runCatching { readDraft(bytes.copyOf(2_000).inputStream(), ConvertibleDocument.DOC) }.getOrNull())
    }

    /** Fichier `.doc` minimal : conteneur, en-tête, texte d'un seul morceau et une page de chaque mise en forme. */
    private fun document(body: List<Paragraph>, formats: Map<String, IntArray>, note: String?): ByteArray {
        val bodyText = body.joinToString("") { it.text }
        val text = bodyText + note.orEmpty()
        val main = ByteArray(STREAM_SIZE)
        main.put16(0, 0xA5EC)
        main.put16(2, 0xC1)
        text.toByteArray(charset("windows-1252")).copyInto(main, TEXT_OFFSET)
        main.put32(0x4C, bodyText.length)
        main.put32(0x50, note?.length ?: 0)

        // Passages mis en forme, dans l'ordre du texte.
        val marks = formats.map { (word, format) -> text.indexOf(word) to (word.length to format) }.sortedBy { it.first }
        val runs = mutableListOf<Pair<Int, IntArray?>>()
        var end = 0
        marks.forEach { (start, mark) ->
            if (start > end) runs += end to null
            runs += start to mark.second
            end = start + mark.first
        }
        runs += end to null
        main.writePage(TEXT_PAGE, runs.map { it.first } + text.length, entrySize = 1) { at, index, room ->
            runs[index].second?.let { format ->
                val start = room(format.size + 1)
                main[at] = (start / 2).toByte()
                main[TEXT_PAGE + start] = format.size.toByte()
                format.forEachIndexed { rank, byte -> main[TEXT_PAGE + start + 1 + rank] = byte.toByte() }
            }
        }
        val starts = body.runningFold(0) { at, paragraph -> at + paragraph.text.length }
        main.writePage(PARAGRAPH_PAGE, starts, entrySize = 13) { at, index, room ->
            val paragraph = body[index]
            // Longueur écrite sous sa forme paire : un octet nul, puis le nombre de mots.
            val words = (paragraph.properties.size + 3) / 2
            val start = room(2 + 2 * words)
            main[at] = (start / 2).toByte()
            main[PARAGRAPH_PAGE + start + 1] = words.toByte()
            main.put16(PARAGRAPH_PAGE + start + 2, paragraph.style)
            paragraph.properties.forEachIndexed { rank, byte -> main[PARAGRAPH_PAGE + start + 4 + rank] = byte.toByte() }
        }

        val table = ByteArrayOutputStream()
        fun section(index: Int, content: ByteArray) {
            main.put32(0x9A + 8 * index, table.size())
            main.put32(0x9E + 8 * index, content.size)
            table.write(content)
        }
        fun ints(vararg values: Int) = ByteArray(4 * values.size).also { out -> values.forEachIndexed { index, value -> out.put32(4 * index, value) } }
        fun shorts(vararg values: Int) = ByteArray(2 * values.size).also { out -> values.forEachIndexed { index, value -> out.put16(2 * index, value) } }
        // Deux styles : le corps de texte et le premier niveau de titre, tous deux sans parent.
        section(1, shorts(4, 2, 10) + shorts(4, 0, 0xFFF1) + shorts(4, 1, 0xFFF1))
        section(12, ints(TEXT_OFFSET, TEXT_OFFSET + text.length, TEXT_PAGE / 512))
        section(13, ints(TEXT_OFFSET, TEXT_OFFSET + bodyText.length, PARAGRAPH_PAGE / 512))
        section(33, byteArrayOf(2) + ints(16) + ints(0, text.length) + shorts(0) + ints(0x40000000 or (TEXT_OFFSET * 2)) + shorts(0))
        if (note != null) {
            section(2, ints(bodyText.indexOf('\u0002'), bodyText.length) + shorts(1))
            section(3, ints(0, note.length, note.length))
        }
        return container(main, table.toByteArray().copyOf(STREAM_SIZE))
    }

    /** Page de mise en forme : bornes des passages au début, leurs propriétés depuis la fin. */
    private fun ByteArray.writePage(page: Int, bounds: List<Int>, entrySize: Int, write: (Int, Int, (Int) -> Int) -> Unit) {
        val count = bounds.size - 1
        this[page + 511] = count.toByte()
        bounds.forEachIndexed { index, position -> put32(page + 4 * index, TEXT_OFFSET + position) }
        var free = 510
        repeat(count) { index ->
            write(page + 4 * (count + 1) + entrySize * index, index) { size ->
                free = (free - size) and 1.inv()
                free
            }
        }
    }

    private fun container(main: ByteArray, table: ByteArray): ByteArray {
        val header = ByteArray(SECTOR)
        intArrayOf(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1).forEachIndexed { index, byte -> header[index] = byte.toByte() }
        header.put16(30, 9)
        header.put32(48, 1)
        header.put32(56, 4096)
        header.put32(60, -2)
        header.put32(68, -2)
        repeat(109) { header.put32(76 + 4 * it, if (it == 0) 0 else -1) }
        val sectors = STREAM_SIZE / SECTOR
        val fat = ByteArray(SECTOR)
        repeat(SECTOR / 4) { fat.put32(4 * it, -1) }
        fat.put32(0, -3)
        fat.put32(4, -2)
        repeat(2) { stream -> repeat(sectors) { fat.put32(4 * (2 + stream * sectors + it), if (it == sectors - 1) -2 else 3 + stream * sectors + it) } }
        val directory = ByteArray(SECTOR)
        listOf(Triple("Root Entry", 5, -2), Triple("WordDocument", 2, 2), Triple("0Table", 2, 2 + sectors)).forEachIndexed { index, (name, type, start) ->
            val at = 128 * index
            name.toByteArray(Charsets.UTF_16LE).copyInto(directory, at)
            directory.put16(at + 64, 2 * name.length + 2)
            directory[at + 66] = type.toByte()
            directory.put32(at + 116, start)
            directory.put32(at + 120, if (type == 5) 0 else STREAM_SIZE)
        }
        return header + fat + directory + main + table
    }

    private fun ByteArray.put16(at: Int, value: Int) {
        this[at] = value.toByte()
        this[at + 1] = (value shr 8).toByte()
    }

    private fun ByteArray.put32(at: Int, value: Int) {
        put16(at, value)
        put16(at + 2, value shr 16)
    }

    private companion object {
        const val SECTOR = 512
        const val STREAM_SIZE = 8192
        const val MAIN_OFFSET = 3 * SECTOR
        const val TEXT_OFFSET = 0x400
        const val TEXT_PAGE = 4096
        const val PARAGRAPH_PAGE = 4608
    }
}
